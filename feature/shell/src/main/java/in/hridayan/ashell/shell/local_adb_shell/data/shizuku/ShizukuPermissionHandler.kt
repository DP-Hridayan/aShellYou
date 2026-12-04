package `in`.hridayan.ashell.shell.local_adb_shell.data.shizuku

import android.content.pm.PackageManager
import `in`.hridayan.ashell.core.common.result.runQuietly
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

class ShizukuPermissionHandler {

    private val _permissionGranted: MutableStateFlow<Boolean> =
        MutableStateFlow(getInitialPermissionState())
    val permissionGranted: StateFlow<Boolean> get() = _permissionGranted

    private var permissionListener: Shizuku.OnRequestPermissionResultListener

    init {
        permissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
            val granted = result == PackageManager.PERMISSION_GRANTED
            _permissionGranted.value = granted
            Shizuku.removeRequestPermissionResultListener(permissionListener)
        }
        observeBinderLifecycle()
    }

    private fun observeBinderLifecycle() {
        runQuietly {
            Shizuku.addBinderReceivedListener { refreshPermissionState() }
            Shizuku.addBinderDeadListener { _permissionGranted.value = false }
        }
    }

    private fun getInitialPermissionState(): Boolean {
        return runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun hasPermission(): Boolean = getInitialPermissionState()

    fun requestPermission() {
        if (!Shizuku.pingBinder()) return
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.requestPermission(0)
    }

    fun refreshPermissionState() {
        _permissionGranted.value = getInitialPermissionState()
    }
}
