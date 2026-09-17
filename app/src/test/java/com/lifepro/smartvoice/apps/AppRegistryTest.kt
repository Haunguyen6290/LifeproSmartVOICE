package com.lifepro.smartvoice.apps

import org.junit.Assert.*
import org.junit.Test
import com.lifepro.smartvoice.action.ActionRegistry
import com.lifepro.smartvoice.intent.VoiceAction
import com.lifepro.smartvoice.settings.DeviceProfile

class AppRegistryTest {

    @Test fun findById_youtube() {
        val app = AppRegistry.findById("youtube")
        assertNotNull(app)
        assertEquals("com.google.android.youtube", app!!.packageName)
    }

    @Test fun findById_unknown_null() {
        assertNull(AppRegistry.findById("unknown_app"))
    }

    @Test fun findNavigationApp_default_isGoogleMaps() {
        assertEquals("googleMaps", AppRegistry.findNavigationApp(null)?.id)
    }

    @Test fun findNavigationApp_vietmap() {
        assertEquals("vietmapLive", AppRegistry.findNavigationApp("vietmapLive")?.id)
    }

    @Test fun findNavigationApp_alias_vietmap() {
        assertEquals("vietmapLive", AppRegistry.findNavigationApp("vietmap")?.id)
    }

    @Test fun resolveNavAppId_aliases() {
        assertEquals("vietmapLive", AppRegistry.resolveNavAppId("Vietmap"))
        assertEquals("gofa", AppRegistry.resolveNavAppId("GOFA"))
        assertEquals("googleMaps", AppRegistry.resolveNavAppId("bản đồ"))
    }

    @Test fun actionRegistry_allowed() {
        assertTrue(ActionRegistry.isAllowed(VoiceAction.OPEN_APP))
        assertTrue(ActionRegistry.isAllowed(VoiceAction.NAVIGATE))
        assertTrue(ActionRegistry.isAllowed(VoiceAction.UNKNOWN))
    }

    @Test fun deviceProfile_defaults() {
        val p = DeviceProfile()
        assertEquals("Lifepro SmartBOX", p.device)
        assertEquals("vi-VN", p.defaultLanguage)
        assertEquals("VOICE_INTERACTION_SERVICE", p.voiceAssistantMode)
    }
}
