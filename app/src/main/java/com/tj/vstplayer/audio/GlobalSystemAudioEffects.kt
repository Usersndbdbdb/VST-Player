package com.tj.vstplayer.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.os.Build
import android.util.Log

data class SessionFxGroup(
    val sessionId: Int,
    val packageName: String,
    val equalizer: Equalizer?,
    val bassBoost: BassBoost?,
    val presetReverb: PresetReverb?,
    val dynamicsProcessing: DynamicsProcessing?
)

class GlobalSystemAudioEffects {

    fun enableGlobalEffects(): Boolean = Companion.enableGlobalEffects()
    fun disableGlobalEffects() = Companion.disableGlobalEffects()
    fun isGlobalEnabled(): Boolean = Companion.isGlobalEnabled()
    fun setEqBandGain(bandIndex: Int, gainDb: Float) = Companion.setEqBandGain(bandIndex, gainDb)
    fun setCompressorParams(thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, makeupDb: Float) =
        Companion.setCompressorParams(thresholdDb, ratio, attackMs, releaseMs, makeupDb)
    fun setLimiterParams(ceilingDb: Float, thresholdDb: Float, releaseMs: Float) =
        Companion.setLimiterParams(ceilingDb, thresholdDb, releaseMs)
    fun testSquashCompressor() = Companion.testSquashCompressor()

    companion object {
        private const val TAG = "LiteEffects"

        val activeSessions = mutableMapOf<Int, SessionFxGroup>()
        private var isGloballyEnabled = false
        private var isDynamicsProcessingSupported = false

        private val eqBandGainsDb = FloatArray(10) { 0.0f }

        private var compThresholdDb: Float = -18.0f
        private var compRatio: Float = 4.0f
        private var compAttackMs: Float = 20.0f
        private var compReleaseMs: Float = 150.0f
        private var compMakeupDb: Float = 0.0f

        private var limiterCeilingDb: Float = -0.1f
        private var limiterThresholdDb: Float = -0.5f
        private var limiterReleaseMs: Float = 50.0f

        init {
            queryAvailableEffects()
        }

        private fun queryAvailableEffects() {
            try {
                val descriptors = AudioEffect.queryEffects() ?: emptyArray()
                Log.i(TAG, "========== QUERY AUDIO EFFECTS (${descriptors.size} Available) ==========")
                var foundDp = false

                for (desc in descriptors) {
                    val isDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        desc.type == AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING
                    } else {
                        false
                    }
                    if (isDp) foundDp = true
                    Log.i(TAG, "Effect Name: '${desc.name}' | Implementor: '${desc.implementor}' | Type: ${desc.type} | UUID: ${desc.uuid} ${if (isDp) "[DYNAMICS_PROCESSING]" else ""}")
                }

                isDynamicsProcessingSupported = foundDp && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                Log.i(TAG, "DynamicsProcessing Supported on Device: $isDynamicsProcessingSupported (SDK: ${Build.VERSION.SDK_INT})")
                Log.i(TAG, "=========================================================================")
            } catch (e: Exception) {
                Log.e(TAG, "Error querying audio effects", e)
            }
        }

        fun attachSession(sessionId: Int, packageName: String = "unknown") {
            if (!isGloballyEnabled) {
                Log.d(TAG, "[ATTACH_IGNORED] Lite mode is globally disabled. Session ID: $sessionId ($packageName)")
                return
            }

            if (sessionId == 0 || sessionId == AudioEffect.ERROR_BAD_VALUE) {
                Log.d(TAG, "[ATTACH_IGNORED] Invalid or Session 0 ignored. Session ID: $sessionId")
                return
            }

            if (activeSessions.containsKey(sessionId)) {
                Log.d(TAG, "[ATTACH_DUPLICATE] Session ID $sessionId already attached. Ignoring duplicate broadcast.")
                return
            }

            try {
                var dp: DynamicsProcessing? = null
                var eq: Equalizer? = null
                var bb: BassBoost? = null
                var pr: PresetReverb? = null

                if (isDynamicsProcessingSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    try {
                        val dpConfig = DynamicsProcessing.Config.Builder(
                            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                            2, // Stereo channel count
                            true, // Enable PreEQ
                            3, // 3 PreEQ bands
                            true, // Enable MBC
                            1, // 1 MBC band
                            false, // Disable PostEQ
                            0,
                            true // Enable Limiter
                        ).build()

                        dp = DynamicsProcessing(0, sessionId, dpConfig)
                        dp.enabled = true
                        Log.i(TAG, "[DP_INIT_SUCCESS] Attached DynamicsProcessing to Session $sessionId ($packageName) | setEnabled(): ${dp.enabled}")
                    } catch (e: Exception) {
                        Log.e(TAG, "[DP_INIT_FAILED] Could not attach DynamicsProcessing to Session $sessionId: ${e.message}", e)
                        dp = null
                    }
                }

                if (dp == null) {
                    try {
                        eq = Equalizer(0, sessionId).apply { enabled = true }
                        Log.i(TAG, "[EQ_INIT_SUCCESS] Attached Equalizer fallback to Session $sessionId ($packageName) | setEnabled(): ${eq.enabled}")
                    } catch (e: Exception) {
                        Log.e(TAG, "[EQ_INIT_FAILED] Session $sessionId: ${e.message}")
                    }
                }

                try {
                    bb = BassBoost(0, sessionId).apply { enabled = true }
                    Log.i(TAG, "[BB_INIT] Attached BassBoost to Session $sessionId ($packageName) | setEnabled(): ${bb.enabled}")
                } catch (e: Exception) {
                    Log.e(TAG, "[BB_INIT_FAILED] Session $sessionId: ${e.message}")
                }

                try {
                    pr = PresetReverb(0, sessionId).apply {
                        preset = PresetReverb.PRESET_SMALLROOM
                        enabled = true
                    }
                    Log.i(TAG, "[REVERB_INIT] Attached PresetReverb (PRESET_SMALLROOM) to Session $sessionId ($packageName) | setEnabled(): ${pr.enabled}")
                } catch (e: Exception) {
                    Log.e(TAG, "[REVERB_INIT_FAILED] Session $sessionId: ${e.message}")
                }

                val group = SessionFxGroup(sessionId, packageName, eq, bb, pr, dp)
                activeSessions[sessionId] = group

                applyGainsToGroup(group)

                Log.i(TAG, "[SESSION_ATTACHED] Successfully configured Session ID: $sessionId ($packageName) | Total Active Sessions: ${activeSessions.size}")
            } catch (e: Exception) {
                Log.e(TAG, "[ATTACH_FAILED] Session ID: $sessionId - ${e.message}", e)
            }
        }

        fun detachSession(sessionId: Int) {
            val group = activeSessions.remove(sessionId) ?: run {
                Log.d(TAG, "[DETACH_IGNORED] Session ID $sessionId not found in active map.")
                return
            }

            try {
                group.dynamicsProcessing?.enabled = false
                group.equalizer?.enabled = false
                group.bassBoost?.enabled = false
                group.presetReverb?.enabled = false

                group.dynamicsProcessing?.release()
                group.equalizer?.release()
                group.bassBoost?.release()
                group.presetReverb?.release()

                Log.i(TAG, "[SESSION_DETACHED] Detached & Released AudioEffects for Session ID: $sessionId (${group.packageName})")
            } catch (e: Exception) {
                Log.e(TAG, "[DETACH_FAILED] Error detaching Session ID: $sessionId - ${e.message}", e)
            }
        }

        private fun applyGainsToGroup(group: SessionFxGroup) {
            try {
                if (group.dynamicsProcessing != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val dp = group.dynamicsProcessing
                    dp.enabled = true

                    val eq0 = dp.getPreEqByChannelIndex(0)

                    val lowAvg = (eqBandGainsDb[0] + eqBandGainsDb[1] + eqBandGainsDb[2] + eqBandGainsDb[3]) / 4.0f
                    val midAvg = (eqBandGainsDb[4] + eqBandGainsDb[5] + eqBandGainsDb[6]) / 3.0f
                    val highAvg = (eqBandGainsDb[7] + eqBandGainsDb[8] + eqBandGainsDb[9]) / 3.0f

                    val band0 = eq0.getBand(0).apply { gain = lowAvg; cutoffFrequency = 250.0f; isEnabled = true }
                    val band1 = eq0.getBand(1).apply { gain = midAvg; cutoffFrequency = 1000.0f; isEnabled = true }
                    val band2 = eq0.getBand(2).apply { gain = highAvg; cutoffFrequency = 4000.0f; isEnabled = true }

                    dp.setPreEqBandAllChannelsTo(0, band0)
                    dp.setPreEqBandAllChannelsTo(1, band1)
                    dp.setPreEqBandAllChannelsTo(2, band2)

                    val mbc0 = dp.getMbcByChannelIndex(0)
                    val mbcBand = mbc0.getBand(0).apply {
                        threshold = compThresholdDb
                        ratio = compRatio
                        attackTime = compAttackMs
                        releaseTime = compReleaseMs
                        postGain = compMakeupDb
                        isEnabled = true
                    }
                    dp.setMbcBandAllChannelsTo(0, mbcBand)

                    val limiter0 = dp.getLimiterByChannelIndex(0).apply {
                        threshold = limiterThresholdDb
                        ratio = 10.0f
                        attackTime = 1.0f
                        releaseTime = limiterReleaseMs
                        postGain = limiterCeilingDb
                        isEnabled = true
                    }
                    dp.setLimiterAllChannelsTo(limiter0)
                }

                if (group.dynamicsProcessing == null && group.equalizer != null) {
                    val eq = group.equalizer
                    eq.enabled = true

                    val numBands = eq.numberOfBands
                    val bandRange = eq.bandLevelRange ?: shortArrayOf(-1500, 1500)
                    val minLevel = bandRange[0]
                    val maxLevel = bandRange[1]

                    for (b in 0 until numBands) {
                        val bandIdx = b.toShort()
                        val centerFreqHz = eq.getCenterFreq(bandIdx) / 1000
                        val bandEqIndex = when {
                            centerFreqHz < 45 -> 0
                            centerFreqHz in 45..90 -> 1
                            centerFreqHz in 91..180 -> 2
                            centerFreqHz in 181..350 -> 3
                            centerFreqHz in 351..750 -> 4
                            centerFreqHz in 751..1500 -> 5
                            centerFreqHz in 1501..3000 -> 6
                            centerFreqHz in 3001..6000 -> 7
                            centerFreqHz in 6001..12000 -> 8
                            else -> 9
                        }
                        val milliBels = (eqBandGainsDb[bandEqIndex] * 100f).toInt().coerceIn(minLevel.toInt(), maxLevel.toInt()).toShort()
                        eq.setBandLevel(bandIdx, milliBels)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "[PARAMS_APPLY_FAILED] Session: ${group.sessionId} - ${e.message}", e)
            }
        }

        fun enableGlobalEffects(): Boolean {
            isGloballyEnabled = true
            Log.i(TAG, "[LITE_MODE_ENABLED] Enabling Lite Mode. Waiting for app audio session broadcasts...")
            return true
        }

        fun disableGlobalEffects() {
            isGloballyEnabled = false
            Log.i(TAG, "[LITE_MODE_DISABLED] Disabling Lite Mode Audio Effects...")
            val sessionIds = activeSessions.keys.toList()
            for (id in sessionIds) {
                detachSession(id)
            }
            activeSessions.clear()
        }

        fun isGlobalEnabled(): Boolean = isGloballyEnabled

        fun setEqBandGain(bandIndex: Int, gainDb: Float) {
            if (bandIndex in 0..9) {
                eqBandGainsDb[bandIndex] = gainDb
                activeSessions.values.forEach { applyGainsToGroup(it) }
            }
        }

        fun setCompressorParams(thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, makeupDb: Float) {
            compThresholdDb = thresholdDb
            compRatio = ratio
            compAttackMs = attackMs
            compReleaseMs = releaseMs
            compMakeupDb = makeupDb
            activeSessions.values.forEach { applyGainsToGroup(it) }
        }

        fun setLimiterParams(ceilingDb: Float, thresholdDb: Float, releaseMs: Float) {
            limiterCeilingDb = ceilingDb
            limiterThresholdDb = thresholdDb
            limiterReleaseMs = releaseMs
            activeSessions.values.forEach { applyGainsToGroup(it) }
        }

        fun testSquashCompressor() {
            Log.i(TAG, "========== [TEST SQUASH COMPRESSOR TRIGGERED] ==========")
            setCompressorParams(
                thresholdDb = -40.0f,
                ratio = 10.0f,
                attackMs = 5.0f,
                releaseMs = 50.0f,
                makeupDb = 12.0f
            )
        }
    }
}
