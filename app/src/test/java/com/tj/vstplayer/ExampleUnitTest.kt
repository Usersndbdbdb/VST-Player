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
            eqGains = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            isCompEnabled = false, compThresh = -18f, compRatio = 4f, compAttack = 20f, compRelease = 150f, compMakeup = 0f,
            isDelayEnabled = false, delayTime = 250f, delayFeedback = 0.4f, delayWet = 0.4f,
            isReverbEnabled = false, reverbRoom = 0.5f, reverbDamp = 0.5f, reverbWet = 0.33f,
            isLimiterEnabled = true, limiterCeiling = -0.1f, limiterThresh = -0.5f
        )

        val baseKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, baseDspState)

        // 1. Change EQ gain band 0
        val modifiedEqState = baseDspState.copy(eqGains = floatArrayOf(3.0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f))
        val eqKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modifiedEqState)
        assertNotEquals("Cache key must invalidate on EQ change", baseKey, eqKey)

        // 2. Change Compressor Threshold
        val modifiedCompState = baseDspState.copy(isCompEnabled = true, compThresh = -24.0f)
        val compKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modifiedCompState)
        assertNotEquals("Cache key must invalidate on Compressor change", baseKey, compKey)

        // 3. Change Delay Time
        val modifiedDelayState = baseDspState.copy(isDelayEnabled = true, delayTime = 500.0f)
        val delayKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modifiedDelayState)
        assertNotEquals("Cache key must invalidate on Delay change", baseKey, delayKey)

        // 4. Change Reverb Room Size
        val modifiedReverbState = baseDspState.copy(isReverbEnabled = true, reverbRoom = 0.8f)
        val reverbKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modifiedReverbState)
        assertNotEquals("Cache key must invalidate on Reverb change", baseKey, reverbKey)

        // 5. Change Limiter Ceiling
        val modifiedLimiterState = baseDspState.copy(limiterCeiling = -1.0f)
        val limiterKey = AudioDspCacheManager.generateCacheKeyString(fileUriString, fileSize, modifiedLimiterState)
        assertNotEquals("Cache key must invalidate on Limiter change", baseKey, limiterKey)
    }
}
