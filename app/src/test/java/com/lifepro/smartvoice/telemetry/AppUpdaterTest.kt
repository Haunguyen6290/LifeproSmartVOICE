package com.lifepro.smartvoice.telemetry

import org.junit.Assert.*
import org.junit.Test

class AppUpdaterTest {

    @Test fun isNewerVersion_semverCases() {
        assertTrue(AppUpdater.isNewerVersion("3.0.8", "3.0.7"))
        assertTrue(AppUpdater.isNewerVersion("3.0.10", "3.0.7"))
        assertTrue(AppUpdater.isNewerVersion("3.1.0", "3.0.99"))
        assertTrue(AppUpdater.isNewerVersion("4.0.0", "3.9.9"))
        assertFalse(AppUpdater.isNewerVersion("3.0.7", "3.0.7"))
        assertFalse(AppUpdater.isNewerVersion("3.0.6", "3.0.7"))
        assertFalse(AppUpdater.isNewerVersion("2.6.13", "3.0.0"))
        assertFalse(AppUpdater.isNewerVersion("", "3.0.7"))
    }

    @Test fun isTrustedDownloadUrl_strictRepoReleaseOnly() {
        assertTrue(
            AppUpdater.isTrustedDownloadUrl(
                "https://github.com/Haunguyen6290/LifeproSmartVOICE/releases/download/v3.0.8/SmartVOICE_v3.0.8_release.apk"
            )
        )
        assertFalse(
            AppUpdater.isTrustedDownloadUrl(
                "https://github.com/OtherUser/LifeproSmartVOICE/releases/download/v3.0.8/app.apk"
            )
        )
        assertFalse(
            AppUpdater.isTrustedDownloadUrl(
                "https://objects.githubusercontent.com/some-other-repo/evil.apk"
            )
        )
        assertFalse(
            AppUpdater.isTrustedDownloadUrl(
                "http://github.com/Haunguyen6290/LifeproSmartVOICE/releases/download/v3.0.8/app.apk"
            )
        )
    }

    @Test fun sanitizeFileName_blocksPathTraversal() {
        assertEquals("3.0.8", AppUpdater.sanitizeFileName("3.0.8"))
        assertFalse(AppUpdater.sanitizeFileName("../../evil/app.apk").contains("/"))
        assertFalse(AppUpdater.sanitizeFileName("a\\b\\c.apk").contains("\\"))
        assertEquals("update.apk", AppUpdater.sanitizeFileName("///"))
    }
}
