package com.mcusite.roadmap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun semverComparisonHandlesStableAndPrereleases() {
        assertTrue(isNewerAppVersion("v1.0.10", "1.0.2"))
        assertTrue(isNewerAppVersion("v1.1.0", "1.0.0"))
        assertTrue(isNewerAppVersion("1.0.0", "1.0.0-beta.1"))
        assertFalse(isNewerAppVersion("1.0.0-beta.1", "1.0.0"))
        assertTrue(isNewerAppVersion("v1.0.1-beta.2", "1.0.1-beta.1"))
        assertTrue(isNewerAppVersion("v1.0.1-beta.1", "1.0.0"))
        assertFalse(isNewerAppVersion("v1.0.0", "1.0.0"))
        assertFalse(isNewerAppVersion("0.3.2-beta.1", "1.0.0"))
    }
}
