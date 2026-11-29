package `in`.hridayan.ashell.core.common.domain.shell

object ShellOutputClassifier {

    fun isAndroid17SystemUninstallBlocked(text: String): Boolean =
        text.contains(ShellCompatConstants.ANDROID17_SYSTEM_UNINSTALL_BLOCK, ignoreCase = true)

    fun isPmHidePermissionDenied(text: String): Boolean =
        text.contains(ShellCompatConstants.PM_MANAGE_USERS_PERMISSION)

    fun isPmPermissionDenied(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("securityexception") &&
            (lower.contains("neither user") || lower.contains("permission"))
    }
}
