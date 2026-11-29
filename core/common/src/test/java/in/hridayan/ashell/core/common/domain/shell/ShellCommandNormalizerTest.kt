package `in`.hridayan.ashell.core.common.domain.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class ShellCommandNormalizerTest {

    @Test
    fun `keeps standard shell command unchanged`() {
        assertEquals(
            "pm list packages -3",
            ShellCommandNormalizer.normalize("  pm list packages -3  ")
        )
    }

    @Test
    fun `strips adb shell prefix`() {
        assertEquals(
            "pm uninstall --user 0 com.example.app",
            ShellCommandNormalizer.normalize("adb shell pm uninstall --user 0 com.example.app")
        )
    }

    @Test
    fun `strips adb transport flags before shell`() {
        assertEquals(
            "dumpsys battery",
            ShellCommandNormalizer.normalize("adb -s emulator-5554 shell dumpsys battery")
        )
        assertEquals(
            "getprop ro.build.version.sdk",
            ShellCommandNormalizer.normalize("adb  -d   shell   getprop ro.build.version.sdk")
        )
        assertEquals(
            "id",
            ShellCommandNormalizer.normalize("adb -e -t 4 shell id")
        )
        assertEquals(
            "ls /data/local/tmp",
            ShellCommandNormalizer.normalize("adb -H 127.0.0.1 -P 5037 shell ls /data/local/tmp")
        )
    }

    @Test
    fun `preserves quoted arguments after adb shell`() {
        assertEquals(
            "sh -c 'echo hello world'",
            ShellCommandNormalizer.normalize("adb shell sh -c 'echo hello world'")
        )
    }

    @Test
    fun `maps adb uninstall to pm uninstall preserving flags`() {
        assertEquals(
            "pm uninstall com.example.app",
            ShellCommandNormalizer.normalize("adb uninstall com.example.app")
        )
        assertEquals(
            "pm uninstall -k --user 0 com.example.app",
            ShellCommandNormalizer.normalize("adb -s 192.168.1.5:5555 uninstall -k --user 0 com.example.app")
        )
    }

    @Test
    fun `handles empty adb shell gracefully`() {
        assertEquals("", ShellCommandNormalizer.normalize("adb shell"))
        assertEquals("", ShellCommandNormalizer.normalize("adb -s dev shell   "))
    }

    @Test
    fun `normalizes multiline adb shell paste cleanly`() {
        val input = "adb shell pm uninstall --user 0 com.one\nadb -s dev uninstall -k com.two"
        val expected = "pm uninstall --user 0 com.one\npm uninstall -k com.two"
        assertEquals(expected, ShellCommandNormalizer.normalize(input))
    }

    @Test
    fun `does not touch non-adb lines inside shell scripts`() {
        val script = "for p in a b; do\n  echo \"adb shell \$p\"\ndone"
        assertEquals(script, ShellCommandNormalizer.normalize(script))
    }
}
