package com.tj.vstplayer.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.tj.vstplayer.audio.AudioEngineManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.log10

class SystemAudioService : Service() {

    companion object {
        private const val TAG = "SystemAudioService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "vst_system_audio_channel"

        const val ACTION_START = "com.tj.vstplayer.action.START_SYSTEM_AUDIO"
        const val ACTION_STOP = "com.tj.vstplayer.action.STOP_SYSTEM_AUDIO"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        var isServiceRunning = false
            private set
    }

    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode != 0 && resultData != null) {
                    startForegroundNotification()
                    startSystemAudioCapture(resultCode, resultData)
                }
            }
            ACTION_STOP -> {
                stopSystemAudioCapture()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val channelName = "VST System Audio DSP"
        val notificationManager = getSystemService(NotificationManager::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                channelName,
                NotificationManager.IMPORTANCE_LOW
            )
            notificationManager?.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("VST Player — System Audio Capture")
            .setContentText("Processing Spotify & System Audio through C++ DSP Rack")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isServiceRunning = true
    }

    @SuppressLint("MissingPermission")
    private fun startSystemAudioCapture(resultCode: Int, resultData: Intent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.e(TAG, "System Audio Capture requires Android 10 (API 29) or higher")
            return
        }

        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        mediaProjection = projectionManager?.getMediaProjection(resultCode, resultData)

        if (mediaProjection == null) {
            Log.e(TAG, "[CAPTURE_ERROR] Failed to obtain MediaProjection for system audio capture")
            return
        }

        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.i(TAG, "[PROJECTION_STOPPED] MediaProjection callback onStop triggered")
                stopSystemAudioCapture()
            }
        }, Handler(Looper.getMainLooper()))

        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection!!)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .excludeUid(android.os.Process.myUid())
            .build()

        val sampleRate = 48000
        val channelConfig = AudioFormat.CHANNEL_IN_STEREO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT

        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val bufferSize = maxOf(minBufferSize, 19200)

        audioRecord = AudioRecord.Builder()
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(audioFormat)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelConfig)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setAudioPlaybackCaptureConfig(captureConfig)
            .build()

        audioRecord?.startRecording()
        Log.i(TAG, "[CAPTURE_STARTED] AudioRecord recording at $sampleRate Hz Stereo! Excluded UID: ${android.os.Process.myUid()}")

        // Explicitly initialize and start Oboe Native Audio Stream
        val audioEngineManager = AudioEngineManager()
        if (!audioEngineManager.isRunning()) {
            val initOk = audioEngineManager.initAudioEngine()
            val startOk = audioEngineManager.startAudioEngine()
            Log.i(TAG, "[OBOE_STARTUP] Native Audio Engine Init: $initOk | Start: $startOk | isRunning: ${audioEngineManager.isRunning()}")
        } else {
            Log.i(TAG, "[OBOE_ACTIVE] Native Audio Engine is already running (Active Device ID: ${audioEngineManager.getStats().deviceId})")
        }

        audioEngineManager.setLiveStreamingEnabled(true)

        captureJob = CoroutineScope(Dispatchers.IO).launch {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)

            val audioDataShorts = ShortArray(1024)
            val audioDataFloats = FloatArray(1024)

            var peakInputSample = 0.0f
            var sampleCounter = 0
            var totalReads = 0L

            while (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val readShorts = audioRecord?.read(audioDataShorts, 0, audioDataShorts.size) ?: -1
                if (readShorts < 0) {
                    Log.e(TAG, "[CAPTURE_ERROR] AudioRecord read() error code: $readShorts")
                    continue
                }

                if (readShorts > 0) {
                    totalReads++
                    for (i in 0 until readShorts) {
                        val normSample = audioDataShorts[i] / 32768.0f
                        audioDataFloats[i] = normSample
                        peakInputSample = maxOf(peakInputSample, abs(normSample))
                    }
                    audioEngineManager.writeLivePcmData(audioDataFloats, readShorts, 2)

                    sampleCounter += readShorts
                    if (sampleCounter >= 48000) {
                        val inputPeakDb = 20.0f * log10(maxOf(peakInputSample, 1e-5f))
                        val outputPeakDb = audioEngineManager.getOutputPeakDb()
                        val stats = audioEngineManager.getStats()

                        Log.i(TAG, "[DIAG_METER] Reads: $totalReads | Input Peak: %.1f dBFS | Output Peak: %.1f dBFS | Oboe Running: ${stats.isRunning} | Device ID: ${stats.deviceId} | SR: ${stats.sampleRate} Hz".format(inputPeakDb, outputPeakDb))

                        if (peakInputSample < 1e-3f) {
                            Log.w(TAG, "[DIAG_SILENT] Input PCM is quiet - Spotify may be paused or uncapturable")
                        }

                        peakInputSample = 0.0f
                        sampleCounter = 0
                    }
                }
            }
        }
    }

    private fun stopSystemAudioCapture() {
        captureJob?.cancel()
        captureJob = null

        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping audioRecord", e)
        }
        audioRecord = null

        try {
            mediaProjection?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping mediaProjection", e)
        }
        mediaProjection = null

        AudioEngineManager().setLiveStreamingEnabled(false)

        isServiceRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        Log.i(TAG, "[CAPTURE_STOPPED] System Audio Capture Service Stopped Cleanly")
    }

    override fun onDestroy() {
        super.onDestroy()
        stopSystemAudioCapture()
    }
}
