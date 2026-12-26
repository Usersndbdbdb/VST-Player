package com.tj.vstplayer.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

data class DecodedAudioData(
    val fileName: String,
    val mimeType: String,
    val sampleRate: Int,
    val channels: Int,
    val durationSeconds: Float,
    val pcmFloatData: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as DecodedAudioData
        return fileName == other.fileName &&
                mimeType == other.mimeType &&
                sampleRate == other.sampleRate &&
                channels == other.channels &&
                durationSeconds == other.durationSeconds &&
                pcmFloatData.contentEquals(other.pcmFloatData)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + sampleRate
        result = 31 * result + channels
        result = 31 * result + durationSeconds.hashCode()
        result = 31 * result + pcmFloatData.contentHashCode()
        return result
    }
}

object AudioFileDecoder {

    fun decodeUri(context: Context, uri: Uri, onProgress: (Float) -> Unit = {}): DecodedAudioData {
        val fileName = getFileName(context, uri) ?: "audio_file"

        // Fast path for WAV files
        if (fileName.endsWith(".wav", ignoreCase = true)) {
            try {
                val wavData = WavDecoder.decodeUri(context, uri)
                onProgress(1.0f)
                return DecodedAudioData(
                    fileName = wavData.fileName,
                    mimeType = "audio/wav",
                    sampleRate = wavData.sampleRate,
                    channels = wavData.channels,
                    durationSeconds = wavData.durationSeconds,
                    pcmFloatData = wavData.pcmFloatData
                )
            } catch (_: Exception) {
                // Fallback to MediaCodec
            }
        }

        // Universal MediaCodec decoding for MP3, AAC, FLAC, etc.
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)

        var trackIndex = -1
        var format: MediaFormat? = null
        var mimeType = "audio/unknown"

        for (i in 0 until extractor.trackCount) {
            val trackFormat = extractor.getTrackFormat(i)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = trackFormat
                mimeType = mime
                break
            }
        }

        if (trackIndex == -1 || format == null) {
            extractor.release()
            throw IllegalArgumentException("No audio track found in file: $fileName")
        }

        extractor.selectTrack(trackIndex)
        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        val durationSeconds = durationUs.toFloat() / 1_000_000f

        val decoder = MediaCodec.createDecoderByType(mimeType)
        decoder.configure(format, null, null, 0)
        decoder.start()

        val info = MediaCodec.BufferInfo()
        var isExtractorEOS = false
        var isDecoderEOS = false

        val pcmList = ArrayList<FloatArray>(2048)
        var totalFloatSamples = 0
        val maxAllowedSamples = 50_000_000

        val timeoutUs = 5000L

        while (!isDecoderEOS && totalFloatSamples < maxAllowedSamples) {
            if (!isExtractorEOS) {
                val inIndex = decoder.dequeueInputBuffer(timeoutUs)
                if (inIndex >= 0) {
                    val inputBuffer = decoder.getInputBuffer(inIndex)
                    if (inputBuffer != null) {
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            isExtractorEOS = true
                        } else {
                            val sampleTime = extractor.sampleTime
                            decoder.queueInputBuffer(inIndex, 0, sampleSize, sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outIndex = decoder.dequeueOutputBuffer(info, timeoutUs)
            if (outIndex >= 0) {
                val outputBuffer = decoder.getOutputBuffer(outIndex)
                if (outputBuffer != null && info.size > 0) {
                    outputBuffer.position(info.offset)
                    outputBuffer.limit(info.offset + info.size)

                    val pcmBuffer = outputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val numShorts = pcmBuffer.remaining()
                    val floats = FloatArray(numShorts)

                    for (i in 0 until numShorts) {
                        floats[i] = pcmBuffer.get() / 32768.0f
                    }

                    pcmList.add(floats)
                    totalFloatSamples += numShorts

                    if (durationUs > 0) {
                        val progress = (info.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0.0f, 1.0f)
                        onProgress(progress)
                    }
                }

                decoder.releaseOutputBuffer(outIndex, false)

                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    isDecoderEOS = true
                }
            }
        }

        try {
            decoder.stop()
            decoder.release()
            extractor.release()
        } catch (_: Exception) {}

        val fullPcmData = FloatArray(totalFloatSamples)
        var destPos = 0
        for (chunk in pcmList) {
            val copyLen = minOf(chunk.size, totalFloatSamples - destPos)
            if (copyLen <= 0) break
            System.arraycopy(chunk, 0, fullPcmData, destPos, copyLen)
            destPos += copyLen
        }

        val calculatedDuration = if (sampleRate > 0 && channels > 0) {
            (totalFloatSamples / channels).toFloat() / sampleRate.toFloat()
        } else {
            durationSeconds
        }

        onProgress(1.0f)

        return DecodedAudioData(
            fileName = fileName,
            mimeType = mimeType,
            sampleRate = sampleRate,
            channels = channels,
            durationSeconds = calculatedDuration,
            pcmFloatData = fullPcmData
        )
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
