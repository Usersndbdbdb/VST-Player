package com.tj.vstplayer

import com.tj.vstplayer.audio.AudioDspCacheManager
import com.tj.vstplayer.audio.DspStateParams
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun testDspCacheInvalidationOnParameterChange() {
        val fileUriString = "file:///sdcard/music/test.mp3"
        val fileSize = 1048576L

        val baseDspState = DspStateParams(
            isEqEnabled = true,
            eqGains = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            isCompEnabled = false, compThresh = -18f, compRatio = 4f, compAttack = 20f, compRelease = 150f, compMakeup = 0f, compWet = 1.0f,
            isDelayEnabled = false, delayTime = 250f, delayFeedback = 0.4f, delayWet = 0.4f,
            isReverbEnabled = false, reverbRoom = 0.5f, reverbDamp = 0.5f, reverbWet = 0.33f, reverbDry = 1.0f, reverbWidth = 1.0f,
            isLimiterEnabled = true, limiterCeiling = -0.1f, limiterThresh = -0.5f, limiterRelease = 50.0f,
            masterVolume = 0.80f
        )

        val baseKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, baseDspState)

        // 1. Change EQ enabled state
        val modEqEnable = baseDspState.copy(isEqEnabled = false)
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modEqEnable))

        // 2. Change EQ band gain
        val modEqGain = baseDspState.copy(eqGains = floatArrayOf(3.0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f))
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modEqGain))

        // 3. Change Compressor wet mix
        val modCompWet = baseDspState.copy(compWet = 0.5f)
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modCompWet))

        // 4. Change Reverb dry & width
        val modReverbDry = baseDspState.copy(reverbDry = 0.0f)
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modReverbDry))

        // 5. Change Limiter release time
        val modLimiterRel = baseDspState.copy(limiterRelease = 100.0f)
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modLimiterRel))

        // 6. Change Master Volume
        val modMasterVol = baseDspState.copy(masterVolume = 1.0f)
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modMasterVol))

        // 7. Change File size / timestamp
        assertNotEquals(baseKey, AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize + 100, baseDspState))
    }
}
