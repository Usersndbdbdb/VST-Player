package com.tj.vstplayer.audio

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

data class DspPreset(
    val name: String,
    val eqGains: FloatArray, // 10 bands
    val isCompEnabled: Boolean,
    val compThresholdDb: Float,
    val compRatio: Float,
    val compAttackMs: Float,
    val compReleaseMs: Float,
    val compMakeupGainDb: Float,
    val compWetMix: Float,
    val isDelayEnabled: Boolean,
    val delayTimeMs: Float,
    val delayFeedback: Float,
    val delayWet: Float,
    val isReverbEnabled: Boolean,
    val reverbRoomSize: Float,
    val reverbDamping: Float,
    val reverbWet: Float,
    val isLimiterEnabled: Boolean,
    val limiterCeilingDb: Float,
    val limiterThresholdDb: Float,
    val limiterReleaseMs: Float,
    val masterVolume: Float
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as DspPreset
        return name == other.name && eqGains.contentEquals(other.eqGains)
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + eqGains.contentHashCode()
        return result
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("name", name)
            put("eqGains", JSONArray().apply { eqGains.forEach { put(it.toDouble()) } })
            put("isCompEnabled", isCompEnabled)
            put("compThresholdDb", compThresholdDb.toDouble())
            put("compRatio", compRatio.toDouble())
            put("compAttackMs", compAttackMs.toDouble())
            put("compReleaseMs", compReleaseMs.toDouble())
            put("compMakeupGainDb", compMakeupGainDb.toDouble())
            put("compWetMix", compWetMix.toDouble())
            put("isDelayEnabled", isDelayEnabled)
            put("delayTimeMs", delayTimeMs.toDouble())
            put("delayFeedback", delayFeedback.toDouble())
            put("delayWet", delayWet.toDouble())
            put("isReverbEnabled", isReverbEnabled)
            put("reverbRoomSize", reverbRoomSize.toDouble())
            put("reverbDamping", reverbDamping.toDouble())
            put("reverbWet", reverbWet.toDouble())
            put("isLimiterEnabled", isLimiterEnabled)
            put("limiterCeilingDb", limiterCeilingDb.toDouble())
            put("limiterThresholdDb", limiterThresholdDb.toDouble())
            put("limiterReleaseMs", limiterReleaseMs.toDouble())
            put("masterVolume", masterVolume.toDouble())
        }
    }

    companion object {
        fun fromJson(json: JSONObject): DspPreset {
            val eqArr = json.optJSONArray("eqGains") ?: JSONArray()
            val gains = FloatArray(10)
            for (i in 0 until minOf(10, eqArr.length())) {
                gains[i] = eqArr.optDouble(i, 0.0).toFloat()
            }

            return DspPreset(
                name = json.optString("name", "Custom"),
                eqGains = gains,
                isCompEnabled = json.optBoolean("isCompEnabled", false),
                compThresholdDb = json.optDouble("compThresholdDb", -18.0).toFloat(),
                compRatio = json.optDouble("compRatio", 4.0).toFloat(),
                compAttackMs = json.optDouble("compAttackMs", 20.0).toFloat(),
                compReleaseMs = json.optDouble("compReleaseMs", 150.0).toFloat(),
                compMakeupGainDb = json.optDouble("compMakeupGainDb", 0.0).toFloat(),
                compWetMix = json.optDouble("compWetMix", 1.0).toFloat(),
                isDelayEnabled = json.optBoolean("isDelayEnabled", false),
                delayTimeMs = json.optDouble("delayTimeMs", 250.0).toFloat(),
                delayFeedback = json.optDouble("delayFeedback", 0.4).toFloat(),
                delayWet = json.optDouble("delayWet", 0.4).toFloat(),
                isReverbEnabled = json.optBoolean("isReverbEnabled", false),
                reverbRoomSize = json.optDouble("reverbRoomSize", 0.5).toFloat(),
                reverbDamping = json.optDouble("reverbDamping", 0.5).toFloat(),
                reverbWet = json.optDouble("reverbWet", 0.33).toFloat(),
                isLimiterEnabled = json.optBoolean("isLimiterEnabled", true),
                limiterCeilingDb = json.optDouble("limiterCeilingDb", -0.1).toFloat(),
                limiterThresholdDb = json.optDouble("limiterThresholdDb", -0.5).toFloat(),
                limiterReleaseMs = json.optDouble("limiterReleaseMs", 50.0).toFloat(),
                masterVolume = json.optDouble("masterVolume", 0.8).toFloat()
            )
        }
    }
}

object PresetManager {

    private const val PREFS_NAME = "vst_presets_prefs"
    private const val KEY_CUSTOM_PRESETS = "custom_presets_json"

    val BUILT_IN_PRESETS = listOf(
        DspPreset(
            name = "Flat",
            eqGains = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            isCompEnabled = false, compThresholdDb = -18f, compRatio = 4f, compAttackMs = 20f, compReleaseMs = 150f, compMakeupGainDb = 0f, compWetMix = 1f,
            isDelayEnabled = false, delayTimeMs = 250f, delayFeedback = 0.4f, delayWet = 0.4f,
            isReverbEnabled = false, reverbRoomSize = 0.5f, reverbDamping = 0.5f, reverbWet = 0.33f,
            isLimiterEnabled = true, limiterCeilingDb = -0.1f, limiterThresholdDb = -0.5f, limiterReleaseMs = 50f,
            masterVolume = 0.8f
        ),
        DspPreset(
            name = "Bass Boost",
            eqGains = floatArrayOf(8.0f, 6.0f, 4.0f, 2.0f, 0f, 0f, 0f, 1.0f, 2.0f, 3.0f),
            isCompEnabled = true, compThresholdDb = -16f, compRatio = 3f, compAttackMs = 20f, compReleaseMs = 150f, compMakeupGainDb = 2f, compWetMix = 1f,
            isDelayEnabled = false, delayTimeMs = 250f, delayFeedback = 0.4f, delayWet = 0.4f,
            isReverbEnabled = false, reverbRoomSize = 0.5f, reverbDamping = 0.5f, reverbWet = 0.33f,
            isLimiterEnabled = true, limiterCeilingDb = -0.1f, limiterThresholdDb = -0.5f, limiterReleaseMs = 50f,
            masterVolume = 0.8f
        ),
        DspPreset(
            name = "Vocal Clarity",
            eqGains = floatArrayOf(-3.0f, -2.0f, 0f, 2.0f, 4.0f, 5.0f, 4.0f, 3.0f, 2.0f, 1.0f),
            isCompEnabled = true, compThresholdDb = -18f, compRatio = 4f, compAttackMs = 15f, compReleaseMs = 100f, compMakeupGainDb = 3f, compWetMix = 1f,
            isDelayEnabled = false, delayTimeMs = 250f, delayFeedback = 0.4f, delayWet = 0.4f,
            isReverbEnabled = true, reverbRoomSize = 0.3f, reverbDamping = 0.6f, reverbWet = 0.2f,
            isLimiterEnabled = true, limiterCeilingDb = -0.1f, limiterThresholdDb = -0.5f, limiterReleaseMs = 50f,
            masterVolume = 0.8f
        ),
        DspPreset(
            name = "Loudness & Punch",
            eqGains = floatArrayOf(5.0f, 4.0f, 2.0f, 0f, -1.0f, 0f, 2.0f, 4.0f, 5.0f, 6.0f),
            isCompEnabled = true, compThresholdDb = -20f, compRatio = 6f, compAttackMs = 10f, compReleaseMs = 80f, compMakeupGainDb = 5f, compWetMix = 1f,
            isDelayEnabled = false, delayTimeMs = 250f, delayFeedback = 0.4f, delayWet = 0.4f,
            isReverbEnabled = false, reverbRoomSize = 0.5f, reverbDamping = 0.5f, reverbWet = 0.33f,
            isLimiterEnabled = true, limiterCeilingDb = -0.1f, limiterThresholdDb = -0.5f, limiterReleaseMs = 50f,
            masterVolume = 0.8f
        )
    )

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getCustomPresets(context: Context): List<DspPreset> {
        val list = mutableListOf<DspPreset>()
        try {
            val raw = getPrefs(context).getString(KEY_CUSTOM_PRESETS, "[]") ?: "[]"
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                list.add(DspPreset.fromJson(arr.getJSONObject(i)))
            }
        } catch (e: Exception) {
            Log.e("PresetManager", "Error loading custom presets: ${e.message}", e)
        }
        return list
    }

    fun getAllPresets(context: Context): List<DspPreset> {
        return BUILT_IN_PRESETS + getCustomPresets(context)
    }

    fun saveCustomPreset(context: Context, preset: DspPreset) {
        val current = getCustomPresets(context).toMutableList()
        current.removeAll { it.name.equals(preset.name, ignoreCase = true) }
        current.add(preset)

        val arr = JSONArray()
        current.forEach { arr.put(it.toJson()) }

        getPrefs(context).edit().putString(KEY_CUSTOM_PRESETS, arr.toString()).apply()
        Log.i("PresetManager", "Saved custom preset: ${preset.name}")
    }

    fun deleteCustomPreset(context: Context, presetName: String) {
        val current = getCustomPresets(context).toMutableList()
        current.removeAll { it.name.equals(presetName, ignoreCase = true) }

        val arr = JSONArray()
        current.forEach { arr.put(it.toJson()) }

        getPrefs(context).edit().putString(KEY_CUSTOM_PRESETS, arr.toString()).apply()
        Log.i("PresetManager", "Deleted custom preset: $presetName")
    }
}
