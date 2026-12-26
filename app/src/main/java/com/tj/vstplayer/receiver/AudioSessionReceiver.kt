package com.tj.vstplayer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.util.Log
import com.tj.vstplayer.audio.DryOutputMuter
import com.tj.vstplayer.audio.GlobalSystemAudioEffects
import com.tj.vstplayer.service.SystemAudioService

class AudioSessionReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AudioSessionReceiver"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent == null) return

        val action = intent.action
        val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
        val packageName = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "unknown_package"

        Log.i(TAG, "[AUDIO_SESSION_RECEIVER] Broadcast: $action | Session: $sessionId | Package: $packageName")

        if (sessionId == AudioEffect.ERROR_BAD_VALUE || sessionId == 0) {
            Log.w(TAG, "[AUDIO_SESSION_RECEIVER] Ignored invalid session ID ($sessionId)")
            return
        }

        when (action) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                Log.i(TAG, "[SESSION_OPEN] Received OPEN broadcast for Session $sessionId from $packageName")

                // If Capture Mode is active, mute Spotify's dry output so user ONLY hears VST Player's wet output!
                if (SystemAudioService.isServiceRunning) {
                    DryOutputMuter.muteSessionDryOutput(sessionId)
                }

                // If Lite Mode is active, attach AudioEffects
                GlobalSystemAudioEffects.attachSession(sessionId, packageName)
            }
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                Log.i(TAG, "[SESSION_CLOSE] Received CLOSE broadcast for Session $sessionId from $packageName")
                DryOutputMuter.unmuteSessionDryOutput(sessionId)
                GlobalSystemAudioEffects.detachSession(sessionId)
            }
        }
    }
}
