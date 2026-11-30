package `in`.hridayan.ashell.core.common.domain.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UninstallCommandParserTest {

    @Test
    fun `parses basic pm uninstall for user 0`() {
        val spec = UninstallCommandParser.parse("pm uninstall --user 0 com.google.android.calendar")
        assertEquals(
            UninstallCommandSpec(
                packageName = "com.google.android.calendar",
                userId = 0,
                userArg = "0",
                keepData = false,
                versionCode = -1L,
                isExplicitUser = true
            ),
            spec
        )
    }

    @Test
    fun `parses pm uninstall with keep data, single-dash user, and versionCode`() {
        val spec = UninstallCommandParser.parse(
            "pm uninstall -k -user 10 --versionCode 42 com.example.bloat"
        )
        assertEquals(
            UninstallCommandSpec(
                packageName = "com.example.bloat",
                userId = 10,
                userArg = "10",
                keepData = true,
                versionCode = 42L,
                isExplicitUser = true
            ),
            spec
        )
    }

    @Test
    fun `parses cmd package uninstall and adb uninstall seamlessly`() {
        val cmdSpec = UninstallCommandParser.parse("cmd package uninstall --user 0 com.google.android.youtube")
        val adbSpec = UninstallCommandParser.parse("adb -s dev uninstall -k --user 0 com.google.android.youtube")
        assertEquals("com.google.android.youtube", cmdSpec?.packageName)
        assertEquals(0, cmdSpec?.userId)
        assertEquals(true, adbSpec?.keepData)
        assertEquals(0, adbSpec?.userId)
        assertEquals("com.google.android.youtube", adbSpec?.packageName)
    }

    @Test
    fun `parses default user all and user current`() {
        val allDefault = UninstallCommandParser.parse("pm uninstall com.example.app")
        val currentUser = UninstallCommandParser.parse("pm uninstall --user current com.example.app")
        assertEquals(ShellCompatConstants.USER_ALL, allDefault?.userId)
        assertFalse(allDefault?.isExplicitUser ?: true)
        assertEquals(ShellCompatConstants.USER_CURRENT, currentUser?.userId)
        assertEquals("current", currentUser?.userArg)
        assertTrue(currentUser?.isExplicitUser ?: false)
    }

    @Test
    fun `rejects compound shell scripts, help flags, and unrelated commands`() {
        assertNull(UninstallCommandParser.parse("pm uninstall --help"))
        assertNull(UninstallCommandParser.parse("pm uninstall --user 0 com.a && echo DONE"))
        assertNull(UninstallCommandParser.parse("pm uninstall --user 0 com.a; echo next"))
        assertNull(UninstallCommandParser.parse("for p in a b; do pm uninstall --user 0 \$p; done"))
        assertNull(UninstallCommandParser.parse("pm list packages"))
    }

    @Test
    fun `detects whether compound script may invoke uninstall`() {
        assertTrue(UninstallCommandParser.mayInvokeUninstall("for p in a b; do pm uninstall --user 0 \$p; done"))
        assertTrue(UninstallCommandParser.mayInvokeUninstall("cmd package uninstall --user 0 com.a && echo ok"))
        assertTrue(UninstallCommandParser.mayInvokeUninstall("pm  uninstall com.a"))
        assertFalse(UninstallCommandParser.mayInvokeUninstall("pm list packages -s"))
        assertFalse(UninstallCommandParser.mayInvokeUninstall("echo uninstall"))
    }

    @Test
    fun `builds helper cli args faithfully`() {
        val spec = UninstallCommandSpec(
            packageName = "com.example.app",
            userId = 0,
            userArg = "0",
            keepData = true,
            versionCode = 99L,
            isExplicitUser = true
        )
        assertEquals(
            listOf("-k", "--user", "0", "--versionCode", "99", "com.example.app"),
            spec.toHelperArgs()
        )
    }
}
