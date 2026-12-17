package ai.universal.agent.device

import org.junit.Assert.*
import org.junit.Test

class LauncherTest {
    private val calc = LaunchTarget("计算器", "com.android.calculator")
    private val notes = LaunchTarget("Mi Notes", "com.example.notes")
    private val clock = LaunchTarget("Clock", "com.android.deskclock")
    private val apps = listOf(notes, clock, calc)

    @Test fun aliasesMatchChineseAndEnglishInBothDirections() {
        assertEquals(listOf(calc), launcherMatches(apps, "Calculator"))
        assertEquals(listOf(notes), launcherMatches(apps, "笔记"))
        assertEquals(listOf(clock), launcherMatches(apps, "闹钟"))
        assertEquals(listOf(clock), launcherMatches(apps, " CLOCK "))
    }

    @Test fun mixedCaseFullWidthAndSeparatorsDoNotHideMatches() {
        assertEquals(listOf(notes), launcherMatches(apps, "ｍＩ-NOTES"))
        assertEquals(listOf(calc), launcherMatches(apps, "计算"))
        assertEquals(listOf(notes), launcherMatches(apps, "EXAMPLE.NOTES"))
        assertEquals(apps, launcherMatches(apps, "   "))
        assertTrue(launcherMatches(apps, "不存在").isEmpty())
        assertTrue(launcherMatches(apps, "://").isEmpty())
    }

    @Test fun showEveryDuplicateAndPrioritizeExactLabelOverSubstring() {
        val other = LaunchTarget("计算器", "another.calc")
        val extended = LaunchTarget("计算器 Pro", "extended.calc")
        assertEquals(listOf(calc, other, extended), launcherMatches(listOf(extended, calc, other), "计算器"))
        assertEquals(listOf(other), launcherMatches(listOf(calc, other), "another.calc"))
    }

    @Test fun exactPackageWinsOverTextImitatingThePackage() {
        val impostor = LaunchTarget("com.android.calculator", "another.app")
        assertEquals(listOf(calc, impostor), launcherMatches(listOf(impostor, calc), calc.packageName))
    }

    @Test fun labelSanitizationBlocksHiddenLayoutControls() {
        assertEquals("A B C", launcherText(" A\nB\u202eC\u200e"))
        assertEquals(128, launcherText("X".repeat(200)).length)
    }
}
