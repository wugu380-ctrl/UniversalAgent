package ai.universal.agent.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPagesTest {
    @Test fun onlyExactPageIdsCanResolve() {
        for (raw in listOf(
            "", "WIFI", " wifi", "wifi\n", "wifi?toggle=on", "android.settings.WIFI_SETTINGS",
            "com.android.settings", "intent://wifi", "package:com.example", "unknown"
        )) assertNull(raw, SystemPages.find(raw))
    }

    @Test fun allPagesAreDistinctAndHaveFixedSettingsActions() {
        val pages = SystemPages.pagesFor(36)
        assertEquals(pages.size, pages.distinctBy { it.id }.size)
        assertEquals(pages.size, pages.distinctBy { it.action }.size)
        assertEquals(pages.size, pages.distinctBy { it.label }.size)
        for (page in SystemPages.pages) assertEquals(page, SystemPages.find(page.id))
        for (page in pages) {
            assertTrue(page.id.matches(Regex("[a-z_]+")))
            assertTrue(page.label.isNotBlank())
            assertTrue(page.action.matches(Regex("android[.]settings[.][A-Z_]+")))
        }
    }

    @Test fun filterByPublicSdkLevelBeforeCheckingForActivities() {
        val introduced = mapOf(
            "data_usage" to 28, "auto_rotate" to 31, "notifications" to 33, "regional" to 34,
            "region" to 36, "first_day" to 36, "temperature" to 36, "measurements" to 36
        )
        for ((id, sdk) in introduced) {
            assertTrue(id, SystemPages.pagesFor(sdk - 1).none { it.id == id })
            assertTrue(id, SystemPages.pagesFor(sdk).any { it.id == id })
        }
    }

    @Test fun wifiTabletsMustNotAssumeAnNfcChipOrCellularModemFromActivityNames() {
        val tablet = setOf("android.hardware.wifi", "android.hardware.bluetooth")
        for (sdk in listOf(26, 32, 33, 36)) {
            val pages = SystemPages.pagesFor(sdk)
            val candidates = pages.filter { it.supportsHardware(tablet::contains) }
            assertTrue(candidates.none { it.id in setOf("nfc", "mobile", "operator") })
            assertEquals(3, candidates.count { it.id in setOf("wifi", "wifi_ip", "bluetooth") })
            assertEquals("android.hardware.nfc", pages.single { it.id == "nfc" }.requiredFeature)
            val radio = if (sdk >= 33) "android.hardware.telephony.radio.access" else "android.hardware.telephony"
            for (id in listOf("mobile", "operator")) {
                assertEquals(radio, pages.single { it.id == id }.requiredFeature)
            }
            val phone = tablet + radio + "android.hardware.nfc"
            assertTrue(pages.all { it.supportsHardware(phone::contains) })
        }
    }

    @Test fun extraPagesAreNavigationOnly() {
        val actions = SystemPages.pagesFor(36).associate { it.id to it.action }
        for ((id, suffix) in mapOf(
            "airplane" to "AIRPLANE_MODE_SETTINGS", "wifi_ip" to "WIFI_IP_SETTINGS",
            "mobile" to "DATA_ROAMING_SETTINGS", "operator" to "NETWORK_OPERATOR_SETTINGS",
            "data_usage" to "DATA_USAGE_SETTINGS", "vpn" to "VPN_SETTINGS", "nfc" to "NFC_SETTINGS",
            "auto_rotate" to "AUTO_ROTATE_SETTINGS", "screensaver" to "DREAM_SETTINGS",
            "captions" to "CAPTIONING_SETTINGS", "do_not_disturb" to "ZEN_MODE_PRIORITY_SETTINGS",
            "home" to "HOME_SETTINGS", "sync" to "SYNC_SETTINGS",
            "input_language" to "INPUT_METHOD_SUBTYPE_SETTINGS", "hardware_keyboard" to "HARD_KEYBOARD_SETTINGS",
            "dictionary" to "USER_DICTIONARY_SETTINGS", "regional" to "REGIONAL_PREFERENCES_SETTINGS",
            "region" to "REGION_SETTINGS", "first_day" to "FIRST_DAY_OF_WEEK_SETTINGS",
            "temperature" to "TEMPERATURE_UNIT_SETTINGS", "measurements" to "MEASUREMENT_SYSTEM_SETTINGS",
            "regulatory" to "SHOW_REGULATORY_INFO"
        )) assertEquals(id, "android.settings.$suffix", actions[id])
        assertTrue(actions.values.none { action ->
            listOf("VOICE_CONTROL", "REQUEST_", "OVERLAY", "INSTALL", "DEVELOPMENT", "UNKNOWN_APP",
                "ACCESSIBILITY", "WRITE_SETTINGS", "LISTENER", "USAGE_ACCESS").any { it in action }
        })
    }

    @Test fun commonPagesMapToExpectedActions() {
        for ((id, suffix) in mapOf(
            "settings" to "SETTINGS", "wifi" to "WIFI_SETTINGS", "network" to "WIRELESS_SETTINGS",
            "bluetooth" to "BLUETOOTH_SETTINGS", "display" to "DISPLAY_SETTINGS",
            "sound" to "SOUND_SETTINGS", "battery" to "BATTERY_SAVER_SETTINGS",
            "storage" to "INTERNAL_STORAGE_SETTINGS", "apps" to "MANAGE_APPLICATIONS_SETTINGS",
            "location" to "LOCATION_SOURCE_SETTINGS", "print" to "ACTION_PRINT_SETTINGS"
        )) assertEquals("android.settings.$suffix", SystemPages.find(id)?.action)
    }
}
