package com.tj.vstplayer.audio

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

data class MusicFileItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String
)

object MusicFolderHelper {

    fun scanFolderForAudioFiles(context: Context, folderUri: Uri): List<MusicFileItem> {
        val musicList = mutableListOf<MusicFileItem>()
        val folder = DocumentFile.fromTreeUri(context, folderUri) ?: return emptyList()

        val files = folder.listFiles()
        for (file in files) {
            if (file.isFile) {
                val name = file.name ?: ""
                val mime = file.type ?: ""
                val isAudio = mime.startsWith("audio/") ||
                        name.endsWith(".mp3", ignoreCase = true) ||
                        name.endsWith(".wav", ignoreCase = true) ||
                        name.endsWith(".flac", ignoreCase = true) ||
                        name.endsWith(".aac", ignoreCase = true) ||
                        name.endsWith(".m4a", ignoreCase = true) ||
                        name.endsWith(".ogg", ignoreCase = true)

                if (isAudio) {
                    musicList.add(
                        MusicFileItem(
                            uri = file.uri,
                            name = name,
                            sizeBytes = file.length(),
                            mimeType = if (mime.isNotEmpty()) mime else "audio/*"
                        )
                    )
                }
            }
        }
        return musicList.sortedBy { it.name }
    }
}
