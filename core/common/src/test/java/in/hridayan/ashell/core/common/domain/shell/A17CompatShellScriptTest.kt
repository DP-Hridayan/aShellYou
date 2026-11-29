package `in`.hridayan.ashell.core.common.domain.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A17CompatShellScriptTest {

    @Test
    fun `does not wrap scripts that do not invoke pm or cmd package uninstall`() {
        val raw = "dumpsys battery"
        assertEquals(raw, A17CompatShellScript.wrapIfNeeded(raw, "/data/local/tmp/helper.jar"))
    }

    @Test
    fun `wraps compound script referencing pm uninstall cleanly`() {
        val raw = "pm uninstall --user 0 com.google.android.calendar && echo DONE"
        val wrapped = A17CompatShellScript.wrapIfNeeded(raw, "/data/app/base.apk")
        assertTrue(wrapped.contains("pm() {"))
        assertTrue(wrapped.contains("cmd() {"))
        assertTrue(wrapped.contains("CLASSPATH='/data/app/base.apk'"))
        assertTrue(wrapped.contains(ShellCompatConstants.PM_HELPER_MAIN_CLASS))
        assertTrue(wrapped.contains(ShellCompatConstants.ANDROID17_SYSTEM_UNINSTALL_BLOCK))
        assertTrue(wrapped.endsWith("\n$raw"))
    }

    @Test
    fun `escapes single quotes in classpath safely`() {
        val wrapped = A17CompatShellScript.wrapScript(
            "pm uninstall --user 0 com.a",
            "/data/local/tmp/o'hara.jar"
        )
        assertTrue(wrapped.contains("CLASSPATH='/data/local/tmp/o'\"'\"'hara.jar'"))
    }

    @Test
    fun `detects android 17 root-only error and strips only suppressed lines`() {
        val output = listOf(
            "Success",
            "Failure [only root can delete system app for a particular user]"
        )
        assertTrue(
            ShellOutputClassifier.isAndroid17SystemUninstallBlocked(
                "Failure [only root can delete system app for a particular user]"
            )
        )
        assertFalse(ShellOutputClassifier.isAndroid17SystemUninstallBlocked("Success"))
        assertTrue(ShellOutputClassifier.isPmHidePermissionDenied("SecurityException: requires android.permission.MANAGE_USERS"))
        assertTrue(
            ShellOutputClassifier.isPmPermissionDenied(
                "Exception occurred while executing 'uninstall': java.lang.SecurityException: Neither user 10234 nor current process has android.permission.DELETE_PACKAGES."
            )
        )
        assertEquals(1, output.count { ShellOutputClassifier.isAndroid17SystemUninstallBlocked(it) })
    }
}
