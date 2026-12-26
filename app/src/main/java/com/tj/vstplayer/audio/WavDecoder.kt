package com.tj.vstplayer.audio

import android.content.Context
import android.net.Uri
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class WavAudioData(
    val fileName: String,
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val durationSeconds: Float,
    val pcmFloatData: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as WavAudioData
        return fileName == other.fileName &&
                sampleRate == other.sampleRate &&
                channels == other.channels &&
                bitsPerSample == other.bitsPerSample &&
                durationSeconds == other.durationSeconds &&
                pcmFloatData.contentEquals(other.pcmFloatData)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + sampleRate
        result = 31 * result + channels
        result = 31 * result + bitsPerSample
        result = 31 * result + durationSeconds.hashCode()
        result = 31 * result + pcmFloatData.contentHashCode()
        return result
    }
}

object WavDecoder {

    fun decodeUri(context: Context, uri: Uri): WavAudioData {
        val fileName = getFileName(context, uri) ?: "audio.wav"
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Cannot open stream for URI: $uri")

        inputStream.use { stream ->
            return decodeInputStream(stream, fileName)
        }
    }

    private fun decodeInputStream(inputStream: InputStream, fileName: String): WavAudioData {
        val bytes = inputStream.readBytes()
        if (bytes.size < 44) {
            throw IllegalArgumentException("Invalid WAV file: File too small")
        }

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val riffHeader = String(bytes, 0, 4, Charsets.US_ASCII)
        val waveHeader = String(bytes, 8, 4, Charsets.US_ASCII)

        if (riffHeader != "RIFF" || waveHeader != "WAVE") {
            throw IllegalArgumentException("Invalid WAV header: Not a RIFF/WAVE file")
        }

        var offset = 12
        var audioFormat = 1
        var channels = 2
        var sampleRate = 44100
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = buffer.getInt(offset + 4)
            offset += 8

            when (chunkId) {
                "fmt " -> {
                    audioFormat = buffer.getShort(offset).toInt() and 0xFFFF
                    channels = buffer.getShort(offset + 2).toInt() and 0xFFFF
                    sampleRate = buffer.getInt(offset + 4)
                    bitsPerSample = buffer.getShort(offset + 14).toInt() and 0xFFFF
                    offset += chunkSize
                }
                "data" -> {
                    dataOffset = offset
                    dataSize = chunkSize
                    break
                }
                else -> {
                    offset += chunkSize
                }
            }
        }

        if (dataOffset == -1 || dataOffset >= bytes.size) {
            throw IllegalArgumentException("Invalid WAV file: Missing data chunk")
        }

        if (dataOffset + dataSize > bytes.size) {
            dataSize = bytes.size - dataOffset
        }

        if (audioFormat != 1 && audioFormat != 3) {
            throw IllegalArgumentException("Unsupported WAV format: $audioFormat (Only uncompressed PCM & IEEE Float supported)")
        }

        val bytesPerSample = bitsPerSample / 8
        if (bytesPerSample <= 0) {
            throw IllegalArgumentException("Invalid bits per sample: $bitsPerSample")
        }

        val totalSamples = dataSize / bytesPerSample
        val frames = totalSamples / channels
        val durationSeconds = if (sampleRate > 0) frames.toFloat() / sampleRate.toFloat() else 0f

        val pcmFloatData = FloatArray(totalSamples)
        var readPtr = dataOffset

        buffer.position(dataOffset)

        when {
            audioFormat == 3 && bitsPerSample == 32 -> {
                for (i in 0 until totalSamples) {
                    pcmFloatData[i] = buffer.float.coerceIn(-1.0f, 1.0f)
                }
            }
            audioFormat == 1 && bitsPerSample == 16 -> {
                for (i in 0 until totalSamples) {
                    val sampleShort = buffer.short
                    pcmFloatData[i] = sampleShort / 32768.0f
                }
            }
            audioFormat == 1 && bitsPerSample == 24 -> {
                for (i in 0 until totalSamples) {
                    if (readPtr + 3 > bytes.size) break
                    val b0 = bytes[readPtr].toInt() and 0xFF
                    val b1 = bytes[readPtr + 1].toInt() and 0xFF
                    val b2 = bytes[readPtr + 2].toInt()
                    readPtr += 3

                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    pcmFloatData[i] = sample24 / 8388608.0f
                }
            }
            audioFormat == 1 && bitsPerSample == 8 -> {
                for (i in 0 until totalSamples) {
                    if (readPtr >= bytes.size) break
                    val sample8 = bytes[readPtr].toInt() and 0xFF
                    readPtr += 1
                    pcmFloatData[i] = (sample8 - 128) / 128.0f
                }
            }
            else -> {
                throw IllegalArgumentException("Unsupported bit depth: $bitsPerSample bit")
            }
        }

        return WavAudioData(
            fileName = fileName,
            sampleRate = sampleRate,
            channels = channels,
            bitsPerSample = bitsPerSample,
            durationSeconds = durationSeconds,
            pcmFloatData = pcmFloatData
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
