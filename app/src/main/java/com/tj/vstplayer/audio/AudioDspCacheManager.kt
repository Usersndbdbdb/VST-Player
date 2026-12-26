package com.tj.vstplayer.audio

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

data class DspStateParams(
    val isEqEnabled: Boolean,
    val eqGains: FloatArray,
    val isCompEnabled: Boolean,
    val compThresh: Float,
    val compRatio: Float,
    val compAttack: Float,
    val compRelease: Float,
    val compMakeup: Float,
    val compWet: Float,
    val isDelayEnabled: Boolean,
    val delayTime: Float,
    val delayFeedback: Float,
    val delayWet: Float,
    val isReverbEnabled: Boolean,
    val reverbRoom: Float,
    val reverbDamp: Float,
    val reverbWet: Float,
    val reverbDry: Float,
    val reverbWidth: Float,
    val isLimiterEnabled: Boolean,
    val limiterCeiling: Float,
    val limiterThresh: Float,
    val limiterRelease: Float,
    val masterVolume: Float
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as DspStateParams
        return isEqEnabled == other.isEqEnabled &&
                eqGains.contentEquals(other.eqGains) &&
                isCompEnabled == other.isCompEnabled &&
                compThresh == other.compThresh &&
                compRatio == other.compRatio &&
                compAttack == other.compAttack &&
                compRelease == other.compRelease &&
                compMakeup == other.compMakeup &&
                compWet == other.compWet &&
                isDelayEnabled == other.isDelayEnabled &&
                delayTime == other.delayTime &&
                delayFeedback == other.delayFeedback &&
                delayWet == other.delayWet &&
                isReverbEnabled == other.isReverbEnabled &&
                reverbRoom == other.reverbRoom &&
                reverbDamp == other.reverbDamp &&
                reverbWet == other.reverbWet &&
                reverbDry == other.reverbDry &&
                reverbWidth == other.reverbWidth &&
                isLimiterEnabled == other.isLimiterEnabled &&
                limiterCeiling == other.limiterCeiling &&
                limiterThresh == other.limiterThresh &&
                limiterRelease == other.limiterRelease &&
                masterVolume == other.masterVolume
    }

    override fun hashCode(): Int {
        var result = isEqEnabled.hashCode()
        result = 31 * result + eqGains.contentHashCode()
        result = 31 * result + isCompEnabled.hashCode()
        result = 31 * result + compThresh.hashCode()
        result = 31 * result + compRatio.hashCode()
        result = 31 * result + compAttack.hashCode()
        result = 31 * result + compRelease.hashCode()
        result = 31 * result + compMakeup.hashCode()
        result = 31 * result + compWet.hashCode()
        result = 31 * result + isDelayEnabled.hashCode()
        result = 31 * result + delayTime.hashCode()
        result = 31 * result + delayFeedback.hashCode()
        result = 31 * result + delayWet.hashCode()
        result = 31 * result + isReverbEnabled.hashCode()
        result = 31 * result + reverbRoom.hashCode()
        result = 31 * result + reverbDamp.hashCode()
        result = 31 * result + reverbWet.hashCode()
        result = 31 * result + reverbDry.hashCode()
        result = 31 * result + reverbWidth.hashCode()
        result = 31 * result + isLimiterEnabled.hashCode()
        result = 31 * result + limiterCeiling.hashCode()
        result = 31 * result + limiterThresh.hashCode()
        result = 31 * result + limiterRelease.hashCode()
        result = 31 * result + masterVolume.hashCode()
        return result
    }
}

object AudioDspCacheManager {

    private const val TAG = "AudioDspCacheManager"
    private const val CACHE_DIR_NAME = "dsp_audio_cache"
    private const val CACHE_FORMAT_VERSION = "v3_sha256"

    fun generateCacheKey(fileUri: Uri, fileSize: Long, dspState: DspStateParams): String {
        return generateCacheKeyString(fileUri.toString(), fileSize, dspState)
    }

    fun generateCacheKeyString(fileUriStr: String, fileSize: Long, dspState: DspStateParams): String {
        val rawString = StringBuilder().apply {
            append(CACHE_FORMAT_VERSION).append("|")
            append(fileUriStr).append("|")
            append(fileSize).append("|")
            append("eqEn:").append(dspState.isEqEnabled).append("|g:")
            dspState.eqGains.forEach { append(it).append(",") }
            append("|c:").append(dspState.isCompEnabled).append(",").append(dspState.compThresh).append(",").append(dspState.compRatio)
            append(",").append(dspState.compAttack).append(",").append(dspState.compRelease).append(",").append(dspState.compMakeup).append(",").append(dspState.compWet)
            append("|d:").append(dspState.isDelayEnabled).append(",").append(dspState.delayTime).append(",").append(dspState.delayFeedback).append(",").append(dspState.delayWet)
            append("|r:").append(dspState.isReverbEnabled).append(",").append(dspState.reverbRoom).append(",").append(dspState.reverbDamp).append(",").append(dspState.reverbWet).append(",").append(dspState.reverbDry).append(",").append(dspState.reverbWidth)
            append("|l:").append(dspState.isLimiterEnabled).append(",").append(dspState.limiterCeiling).append(",").append(dspState.limiterThresh).append(",").append(dspState.limiterRelease)
            append("|vol:").append(dspState.masterVolume)
        }.toString()

        return sha256Hex(rawString)
    }

    private fun getCacheDir(context: Context): File {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun hasCachedTrack(context: Context, cacheKey: String): Boolean {
        val file = File(getCacheDir(context), "$cacheKey.pcm")
        return file.exists() && file.length() > 0
    }

    fun saveProcessedCache(
        context: Context,
        cacheKey: String,
        decodedData: DecodedAudioData
    ) {
        val cacheFile = File(getCacheDir(context), "$cacheKey.pcm")
        val metaFile = File(getCacheDir(context), "$cacheKey.meta")

        try {
            FileOutputStream(cacheFile).use { fos ->
                val buffer = ByteBuffer.allocate(4096 * 4).order(ByteOrder.LITTLE_ENDIAN)
                val pcm = decodedData.pcmFloatData

                var i = 0
                while (i < pcm.size) {
                    buffer.clear()
                    while (i < pcm.size && buffer.hasRemaining()) {
                        buffer.putFloat(pcm[i])
                        i++
                    }
                    buffer.flip()
                    fos.write(buffer.array(), 0, buffer.limit())
                }
            }

            metaFile.writeText("${decodedData.fileName}\n${decodedData.mimeType}\n${decodedData.sampleRate}\n${decodedData.channels}\n${decodedData.durationSeconds}")
            Log.i(TAG, "Successfully cached processed audio: $cacheKey.pcm (${cacheFile.length() / 1024} KB)")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving processed cache: ${e.message}", e)
        }
    }

    fun loadProcessedCache(context: Context, cacheKey: String): DecodedAudioData? {
        val cacheFile = File(getCacheDir(context), "$cacheKey.pcm")
        val metaFile = File(getCacheDir(context), "$cacheKey.meta")

        if (!cacheFile.exists() || !metaFile.exists()) return null

        try {
            val lines = metaFile.readLines()
            if (lines.size < 5) return null

            val fileName = lines[0]
            val mimeType = lines[1]
            val sampleRate = lines[2].toInt()
            val channels = lines[3].toInt()
            val durationSeconds = lines[4].toFloat()

            val totalFloats = (cacheFile.length() / 4).toInt()
            val floatData = FloatArray(totalFloats)

            FileInputStream(cacheFile).use { fis ->
                val buffer = ByteBuffer.allocate(8192 * 4).order(ByteOrder.LITTLE_ENDIAN)
                var floatIdx = 0
                val channel = fis.channel

                while (floatIdx < totalFloats) {
                    buffer.clear()
                    val bytesRead = channel.read(buffer)
                    if (bytesRead <= 0) break

                    buffer.flip()
                    val floatsToRead = bytesRead / 4
                    for (k in 0 until floatsToRead) {
                        floatData[floatIdx++] = buffer.getFloat()
                    }
                }
            }

            Log.i(TAG, "Successfully loaded processed track from cache: $fileName (${cacheFile.length() / 1024} KB)")
            return DecodedAudioData(
                fileName = "[Cached] $fileName",
                mimeType = mimeType,
                sampleRate = sampleRate,
                channels = channels,
                durationSeconds = durationSeconds,
                pcmFloatData = floatData
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error reading cached track: ${e.message}", e)
            return null
        }
    }

    fun getCacheInfo(context: Context): Pair<Int, Long> {
        val dir = getCacheDir(context)
        val files = dir.listFiles() ?: return Pair(0, 0L)
        val pcmFiles = files.filter { it.extension == "pcm" }
        val totalBytes = pcmFiles.sumOf { it.length() }
        return Pair(pcmFiles.size, totalBytes)
    }

    fun clearCache(context: Context) {
        val dir = getCacheDir(context)
        dir.deleteRecursively()
        dir.mkdirs()
        Log.i(TAG, "Cleared all DSP audio cache")
    }

    private fun sha256Hex(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
