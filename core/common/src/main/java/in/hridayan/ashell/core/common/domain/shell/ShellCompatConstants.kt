package `in`.hridayan.ashell.core.common.domain.shell

object ShellCompatConstants {
    const val USER_ALL = -1
    const val USER_CURRENT = -2
    const val VERSION_CODE_HIGHEST = -1L

    const val PM_HELPER_MAIN_CLASS = "in.hridayan.ashell.core.pmhelper.PackageUninstallerMain"
    const val PM_HELPER_ASSET_NAME = "pm-helper-v1.jar"
    const val PM_HELPER_REMOTE_PREFIX = "/data/local/tmp/ashell-pm-helper"
    const val PM_HELPER_REMOTE_PATH = "/data/local/tmp/ashell-pm-helper-v1.jar"

    const val ANDROID17_SYSTEM_UNINSTALL_BLOCK =
        "only root can delete system app for a particular user"
    const val PM_MANAGE_USERS_PERMISSION = "android.permission.MANAGE_USERS"
}
