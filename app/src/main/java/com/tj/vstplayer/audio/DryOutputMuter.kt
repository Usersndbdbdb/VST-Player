package com.tj.vstplayer.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

class DryOutputMuter {

    companion object {
        private const val TAG = "DryOutputMuter"

        private val mutedEqualizers = ConcurrentHashMap<Int, Equalizer>()
        private val mutedDynamicsProcessings = ConcurrentHashMap<Int, DynamicsProcessing>()

        fun muteSessionDryOutput(sessionId: Int): Boolean {
            if (sessionId == 0 || sessionId == AudioEffect.ERROR_BAD_VALUE) return false
            var success = false
            try {
                if (mutedEqualizers.containsKey(sessionId) || mutedDynamicsProcessings.containsKey(sessionId)) return true

                // Stage 1: Attach DynamicsProcessing on session ID and set -96 dB gain across all stages
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    try {
                        val dpConfig = DynamicsProcessing.Config.Builder(
                            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                            2,
                            true, 3, // 3 PreEQ bands
                            true, 1, // 1 MBC band
                            false, 0,
                            true     // Limiter
                        ).build()

                        val dp = DynamicsProcessing(1000, sessionId, dpConfig)

                        // Mute all PreEQ bands to -96 dB
                        val eq0 = dp.getPreEqByChannelIndex(0)
                        val b0 = eq0.getBand(0).apply { gain = -96.0f; isEnabled = true }
                        val b1 = eq0.getBand(1).apply { gain = -96.0f; isEnabled = true }
                        val b2 = eq0.getBand(2).apply { gain = -96.0f; isEnabled = true }

                        dp.setPreEqBandAllChannelsTo(0, b0)
                        dp.setPreEqBandAllChannelsTo(1, b1)
                        dp.setPreEqBandAllChannelsTo(2, b2)

                        // Mute MBC post gain to -96 dB
                        val mbc0 = dp.getMbcByChannelIndex(0)
                        val mbcBand = mbc0.getBand(0).apply { postGain = -96.0f; isEnabled = true }
                        dp.setMbcBandAllChannelsTo(0, mbcBand)

                        // Mute Limiter post gain to -96 dB
                        val limiter0 = dp.getLimiterByChannelIndex(0).apply { postGain = -96.0f; isEnabled = true }
                        dp.setLimiterAllChannelsTo(limiter0)

                        dp.enabled = true
                        mutedDynamicsProcessings[sessionId] = dp
                        success = true
                        Log.i(TAG, "[DRY_MUTE_DP] Applied -96.0 dB total mute to Dry Session ID $sessionId via DynamicsProcessing!")
                    } catch (e: Exception) {
                        Log.w(TAG, "DynamicsProcessing dry mute failed on session $sessionId: ${e.message}")
                    }
                }

                // Stage 2: Fallback Equalizer set to minimum level
                if (!success) {
                    try {
                        val eq = Equalizer(1000, sessionId)
                        val minLevel = eq.bandLevelRange[0]
                        val numBands = eq.numberOfBands

                        for (b in 0 until numBands) {
                            eq.setBandLevel(b.toShort(), minLevel)
                        }
                        eq.enabled = true
                        mutedEqualizers[sessionId] = eq
                        success = true
                        Log.i(TAG, "[DRY_MUTE_EQ] Applied minimum level ($minLevel mB) to Dry Session ID $sessionId via Equalizer!")
                    } catch (e: Exception) {
                        Log.w(TAG, "Equalizer dry mute failed on session $sessionId: ${e.message}")
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "[DRY_MUTE_ERROR] Error muting Dry Session $sessionId", e)
            }
            return success
        }

        fun unmuteSessionDryOutput(sessionId: Int) {
            val dp = mutedDynamicsProcessings.remove(sessionId)
            if (dp != null) {
                try {
                    dp.enabled = false
                    dp.release()
                    Log.i(TAG, "[DRY_UNMUTE_DP] Released DynamicsProcessing for Session ID $sessionId")
                } catch (e: Exception) {
                    Log.e(TAG, "Error unmuting DP session $sessionId", e)
                }
            }

            val eq = mutedEqualizers.remove(sessionId)
            if (eq != null) {
                try {
                    eq.enabled = false
                    eq.release()
                    Log.i(TAG, "[DRY_UNMUTE_EQ] Released Equalizer for Session ID $sessionId")
                } catch (e: Exception) {
                    Log.e(TAG, "Error unmuting EQ session $sessionId", e)
                }
            }
        }

        fun unmuteAllSessions() {
            val dpSessionIds = mutedDynamicsProcessings.keys.toList()
            for (id in dpSessionIds) {
                unmuteSessionDryOutput(id)
            }
            mutedDynamicsProcessings.clear()

            val eqSessionIds = mutedEqualizers.keys.toList()
            for (id in eqSessionIds) {
                unmuteSessionDryOutput(id)
            }
            mutedEqualizers.clear()
        }
    }
}
