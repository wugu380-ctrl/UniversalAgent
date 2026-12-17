package ai.universal.agent

import ai.universal.agent.device.ScreenReader
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Source-level regression checks. The packaged manifest is checked separately at release. */
class NoRootTest {
    private val module = if (File("src/main/AndroidManifest.xml").isFile) File(".") else File("app")

    @Test fun appKeepsItsOwnUidAndOnlyRequestsReviewedPermissions() {
        val android = "http://schemas.android.com/apk/res/android"
        val manifest = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder().parse(module.resolve("src/main/AndroidManifest.xml")).documentElement
        assertFalse(manifest.hasAttributeNS(android, "sharedUserId"))
        val allowed = setOf(
            "android.permission.INTERNET", "android.permission.RECORD_AUDIO",
            "com.android.alarm.permission.SET_ALARM"
        )
        val nodes = manifest.childNodes
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? Element ?: continue
            if (!element.tagName.startsWith("uses-permission")) continue
            val permission = element.getAttributeNS(android, "name")
            assertTrue("Unreviewed permission: $permission", permission in allowed)
        }
    }

    @Test fun noShellExecutionOrPrivilegeBridgeInAppCode() {
        val forbidden = Regex(
            """\bProcessBuilder\b|\.\s*(?:exec|execv|execve|executeShellCommand)\s*\(|""" +
                """(?i)\b(?:libsu|libsuperuser|rootshell|roottools|rootservice|rikka\.shizuku|shizukuprovider)\b"""
        )
        val sources = module.resolve("src/main").walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
        assertTrue(sources.isNotEmpty())
        for (file in sources + module.resolve("build.gradle.kts")) {
            assertFalse(file.path, forbidden.containsMatchIn(file.readText()))
        }
    }

    @Test fun accessibilityDoesNotInspectOrControlPrivilegeManagers() {
        listOf(
            "com.topjohnwu.magisk", "me.weishu.kernelsu", "com.rifsxd.ksunext",
            "com.sukisu.ultra", "me.bmax.apatch", "moe.shizuku.privileged.api", "rikka.sui",
            "com.koushikdutta.superuser", "eu.chainfire.supersu", "com.noshufou.android.su",
            "com.kingroot.kinguser"
        ).forEach { assertFalse(it, ScreenReader.acceptsPackage(it)) }
        assertTrue(ScreenReader.acceptsPackage("com.android.deskclock"))
    }
}
