package com.tj.vstplayer.audio

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

object VstAppFolderManager {

    private const val TAG = "VstAppFolderManager"
    private const val APP_FOLDER_NAME = "VSTPlayer_Processed"

    fun getAppPersonalFolder(context: Context): File {
        val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), APP_FOLDER_NAME)
        if (!folder.exists()) {
            folder.mkdirs()
        }
        return folder
    }

    fun saveProcessedTrack(
        context: Context,
        trackName: String,
        pcmFloatData: FloatArray,
        sampleRate: Int,
        channels: Int
    ): File? {
        val folder = getAppPersonalFolder(context)
        val cleanName = trackName.replace(Regex("[^a-zA-Z0-9._-]"), "_").substringBeforeLast(".")
        val fileName = "${cleanName}_VSTProcessed.wav"
        val targetFile = File(folder, fileName)

        try {
            val numSamples = pcmFloatData.size
            val dataSize = numSamples * 2 // 16-bit PCM = 2 bytes per sample
            val fileSize = 36 + dataSize

            FileOutputStream(targetFile).use { fos ->
                val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put("RIFF".toByteArray())
                    putInt(fileSize)
                    put("WAVE".toByteArray())
                    put("fmt ".toByteArray())
                    putInt(16) // Subchunk1Size
                    putShort(1) // PCM format
                    putShort(channels.toShort())
                    putInt(sampleRate)
                    putInt(sampleRate * channels * 2) // ByteRate
                    putShort((channels * 2).toShort()) // BlockAlign
                    putShort(16) // BitsPerSample
                    put("data".toByteArray())
                    putInt(dataSize)
                }
                fos.write(header.array())

                val pcmBuffer = ByteBuffer.allocate(8192 * 2).order(ByteOrder.LITTLE_ENDIAN)
                var idx = 0
                while (idx < numSamples) {
                    pcmBuffer.clear()
                    while (idx < numSamples && pcmBuffer.hasRemaining()) {
                        val s = pcmFloatData[idx].coerceIn(-1.0f, 1.0f)
                        pcmBuffer.putShort((s * 32767.0f).toInt().toShort())
                        idx++
                    }
                    pcmBuffer.flip()
                    fos.write(pcmBuffer.array(), 0, pcmBuffer.limit())
                }
            }

            Log.i(TAG, "Successfully saved processed track to App Folder: ${targetFile.absolutePath} (${targetFile.length() / 1024} KB)")
            return targetFile
        } catch (e: Exception) {
            Log.e(TAG, "Error saving processed track to App Folder: ${e.message}", e)
            return null
        }
    }

    fun getProcessedTracksInFolder(context: Context): List<MusicFileItem> {
        val folder = getAppPersonalFolder(context)
        val files = folder.listFiles() ?: return emptyList()

        return files.filter { it.isFile && it.name.endsWith(".wav", ignoreCase = true) }
            .map { file ->
                MusicFileItem(
                    uri = Uri.fromFile(file),
                    name = file.name,
                    sizeBytes = file.length(),
                    mimeType = "audio/wav"
                )
            }
            .sortedByDescending { it.name }
    }

    fun detectAndRemoveDuplicates(context: Context): Int {
        val folder = getAppPersonalFolder(context)
        val files = folder.listFiles()?.filter { it.isFile && it.name.endsWith(".wav", ignoreCase = true) } ?: return 0

        var removedCount = 0
        val seenHashes = mutableMapOf<String, File>()

        for (file in files) {
            val fileHash = getQuickFileHash(file)
            val existing = seenHashes[fileHash]
            if (existing != null) {
                // Duplicate found: Keep the larger or newer file, delete duplicate
                if (file.lastModified() < existing.lastModified()) {
                    if (file.delete()) removedCount++
                } else {
                    if (existing.delete()) removedCount++
                    seenHashes[fileHash] = file
                }
            } else {
                seenHashes[fileHash] = file
            }
        }

        Log.i(TAG, "Detected and removed $removedCount duplicate files from App Folder")
        return removedCount
    }

    private fun getQuickFileHash(file: File): String {
        return try {
            val length = file.length()
            val md = MessageDigest.getInstance("MD5")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(8192)
                var bytesRead = fis.read(buffer)
                if (bytesRead > 0) {
                    md.update(buffer, 0, bytesRead)
                }
            }
            "${length}_${md.digest().joinToString("") { "%02x".format(it) }}"
        } catch (e: Exception) {
            "${file.name}_${file.length()}"
        }
    }
}
