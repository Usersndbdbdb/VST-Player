package com.tj.vstplayer.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.*
import java.nio.ByteOrder
import kotlin.math.min

data class AudioTrackInfo(
    val uri: Uri,
    val fileName: String,
    val durationSeconds: Float,
    val sampleRate: Int,
    val channels: Int
)

class AudioStreamDecoder(private val context: Context) {

    companion object {
        private const val TAG = "AudioStreamDecoder"
    }

    private var extractor: MediaExtractor? = null
    private var decoder: MediaCodec? = null
    private var decodeJob: Job? = null

    @Volatile
    private var isStreaming = false

    var currentTrackInfo: AudioTrackInfo? = null
        private set

    fun prepareTrack(uri: Uri): AudioTrackInfo? {
        stopStreaming()

        val fileName = getFileName(context, uri) ?: "Music Track"
        val ext = MediaExtractor()
        try {
            ext.setDataSource(context, uri, null)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening media extractor for $uri", e)
            return null
        }

        var trackIndex = -1
        var format: MediaFormat? = null

        for (i in 0 until ext.trackCount) {
            val f = ext.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }

        if (trackIndex == -1 || format == null) {
            ext.release()
            return null
        }

        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 48000
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        val durationSecs = durationUs.toFloat() / 1_000_000f

        ext.release()

        currentTrackInfo = AudioTrackInfo(
            uri = uri,
            fileName = fileName,
            durationSeconds = durationSecs,
            sampleRate = sampleRate,
            channels = channels
        )
        return currentTrackInfo
    }

    fun startStreaming(uri: Uri, audioEngineManager: AudioEngineManager, startProgressRatio: Float = 0f, onProgressUpdate: (Float) -> Unit = {}) {
        stopStreaming()

        val track = prepareTrack(uri) ?: return

        decodeJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                extractor = MediaExtractor().apply {
                    setDataSource(context, uri, null)
                }

                var trackIndex = -1
                var format: MediaFormat? = null
                var mimeType = "audio/unknown"

                for (i in 0 until extractor!!.trackCount) {
                    val f = extractor!!.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        trackIndex = i
                        format = f
                        mimeType = mime
                        break
                    }
                }

                if (trackIndex == -1 || format == null) {
                    extractor?.release()
                    return@launch
                }

                extractor!!.selectTrack(trackIndex)

                if (startProgressRatio > 0f && track.durationSeconds > 0f) {
                    val targetUs = (startProgressRatio * track.durationSeconds * 1_000_000f).toLong()
                    extractor!!.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                }

                decoder = MediaCodec.createDecoderByType(mimeType)
                decoder!!.configure(format, null, null, 0)
                decoder!!.start()

                isStreaming = true
                audioEngineManager.setLiveStreamingEnabled(true)

                val info = MediaCodec.BufferInfo()
                var isExtractorEOS = false
                var isDecoderEOS = false
                val timeoutUs = 5000L

                val audioShorts = ShortArray(2048)
                val audioFloats = FloatArray(2048)

                var totalFramesStreamed = (startProgressRatio * track.durationSeconds * track.sampleRate).toLong()
                val startTimeMs = System.currentTimeMillis()
                val startFrames = totalFramesStreamed

                while (isActive && isStreaming && !isDecoderEOS) {
                    if (!isExtractorEOS) {
                        val inIndex = decoder!!.dequeueInputBuffer(timeoutUs)
                        if (inIndex >= 0) {
                            val inBuffer = decoder!!.getInputBuffer(inIndex)
                            if (inBuffer != null) {
                                val sampleSize = extractor!!.readSampleData(inBuffer, 0)
                                if (sampleSize < 0) {
                                    decoder!!.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    isExtractorEOS = true
                                } else {
                                    val sampleTime = extractor!!.sampleTime
                                    decoder!!.queueInputBuffer(inIndex, 0, sampleSize, sampleTime, 0)
                                    extractor!!.advance()
                                }
                            }
                        }
                    }

                    val outIndex = decoder!!.dequeueOutputBuffer(info, timeoutUs)
                    if (outIndex >= 0) {
                        val outBuffer = decoder!!.getOutputBuffer(outIndex)
                        if (outBuffer != null && info.size > 0) {
                            outBuffer.position(info.offset)
                            outBuffer.limit(info.offset + info.size)

                            val pcmBuffer = outBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val numShorts = pcmBuffer.remaining()

                            var shortIdx = 0
                            while (shortIdx < numShorts && isStreaming) {
                                val chunkLen = min(2048, numShorts - shortIdx)
                                pcmBuffer.get(audioShorts, 0, chunkLen)

                                for (k in 0 until chunkLen) {
                                    audioFloats[k] = audioShorts[k] / 32768.0f
                                }

                                audioEngineManager.writeLivePcmData(audioFloats, chunkLen, track.channels)
                                shortIdx += chunkLen

                                val numFramesChunk = chunkLen / track.channels
                                totalFramesStreamed += numFramesChunk

                                // Calculate real-time pacing delay
                                val streamedSecs = (totalFramesStreamed - startFrames).toDouble() / track.sampleRate.toDouble()
                                val elapsedSecs = (System.currentTimeMillis() - startTimeMs).toDouble() / 1000.0

                                val aheadSecs = streamedSecs - elapsedSecs
                                if (aheadSecs > 0.5) { // If buffer is > 0.5 seconds ahead of real-time clock, sleep
                                    val sleepMs = ((aheadSecs - 0.2) * 1000.0).toLong().coerceIn(10L, 100L)
                                    delay(sleepMs)
                                }
                            }

                            if (track.durationSeconds > 0f) {
                                val currentProgress = (totalFramesStreamed.toFloat() / track.sampleRate.toFloat()) / track.durationSeconds
                                withContext(Dispatchers.Main) {
                                    onProgressUpdate(currentProgress.coerceIn(0f, 1f))
                                }
                            }
                        }

                        decoder!!.releaseOutputBuffer(outIndex, false)

                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            isDecoderEOS = true
                            Log.i(TAG, "Completed smooth streaming playback for track: ${track.fileName}")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error during audio stream decoding", e)
            } finally {
                cleanupDecoder()
            }
        }
    }

    fun stopStreaming() {
        isStreaming = false
        decodeJob?.cancel()
        decodeJob = null
        cleanupDecoder()
    }

    private fun cleanupDecoder() {
        try {
            decoder?.stop()
            decoder?.release()
        } catch (_: Exception) {}
        decoder = null

        try {
            extractor?.release()
        } catch (_: Exception) {}
        extractor = null
    }

    private fun getFileName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1 && cursor.moveToFirst()) {
                return cursor.getString(nameIndex)
            }
        }
        return uri.lastPathSegment
    }
}
