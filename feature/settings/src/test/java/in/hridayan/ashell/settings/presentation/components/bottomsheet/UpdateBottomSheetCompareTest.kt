package `in`.hridayan.ashell.settings.presentation.components.bottomsheet

import `in`.hridayan.ashell.core.common.constants.UrlConst
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateBottomSheetCompareTest {

    @Test
    fun `release versions build compare range and compare url`() {
        val result = buildUpdateCompareInfo(
            currentVersion = "v8.1.0",
            latestVersion = "v8.1.1"
        )

        assertEquals("v8.1.0...v8.1.1", result.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/compare/v8.1.0...v8.1.1", result.url)
    }

    @Test
    fun `debug suffix is stripped from current version in compare range`() {
        val result = buildUpdateCompareInfo(
            currentVersion = "v8.1.0-debug",
            latestVersion = "v8.1.1"
        )

        assertEquals("v8.1.0...v8.1.1", result.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/compare/v8.1.0...v8.1.1", result.url)
    }

    @Test
    fun `prerelease debug suffix preserves prerelease tag`() {
        val result = buildUpdateCompareInfo(
            currentVersion = "v8.0.0-alpha02-debug",
            latestVersion = "v8.1.1"
        )

        assertEquals("v8.0.0-alpha02...v8.1.1", result.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/compare/v8.0.0-alpha02...v8.1.1", result.url)
    }

    @Test
    fun `whitespace around versions is trimmed`() {
        val result = buildUpdateCompareInfo(
            currentVersion = " v8.1.0-debug ",
            latestVersion = " v8.1.1 "
        )

        assertEquals("v8.1.0...v8.1.1", result.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/compare/v8.1.0...v8.1.1", result.url)
    }

    @Test
    fun `null or blank current version falls back to latest release tag url`() {
        val nullResult = buildUpdateCompareInfo(
            currentVersion = null,
            latestVersion = "v8.1.1"
        )
        val blankResult = buildUpdateCompareInfo(
            currentVersion = "   ",
            latestVersion = "v8.1.1"
        )

        assertEquals("v8.1.1", nullResult.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/releases/tag/v8.1.1", nullResult.url)
        assertEquals("v8.1.1", blankResult.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/releases/tag/v8.1.1", blankResult.url)
    }

    @Test
    fun `blank latest version falls back to current release tag url`() {
        val result = buildUpdateCompareInfo(
            currentVersion = "v8.1.0-debug",
            latestVersion = ""
        )

        assertEquals("v8.1.0", result.displayText)
        assertEquals("${UrlConst.URL_GITHUB_REPO}/releases/tag/v8.1.0", result.url)
    }

    @Test
    fun `both blank versions produce empty display text and releases url`() {
        val result = buildUpdateCompareInfo(
            currentVersion = "",
            latestVersion = "  "
        )

        assertEquals("", result.displayText)
        assertEquals(UrlConst.URL_GITHUB_RELEASES, result.url)
    }
}
