package `in`.hridayan.ashell.core.presentation.permission

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.hridayan.ashell.core.common.network.LocalNetworkPermission

private const val PACKAGE_SCHEME = "package"

/**
 * Tracks Android 17's local network permission and exposes helpers to trigger the runtime prompt
 * or open system app details when permanently denied.
 *
 * @param onResult runs with the answer each time the system prompt closes.
 */
@Composable
fun rememberLocalNetworkAccess(
    onResult: (granted: Boolean) -> Unit = {}
): LocalNetworkAccessState {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(LocalNetworkPermission.isGranted(context)) }
    var permanentlyDenied by remember { mutableStateOf(false) }

    OnResumeEffect {
        val nowGranted = LocalNetworkPermission.isGranted(context)
        granted = nowGranted
        if (nowGranted) permanentlyDenied = false
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { result ->
        granted = result
        permanentlyDenied = !result && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                LocalNetworkPermission.PERMISSION
            )
        onResult(result)
    }

    return LocalNetworkAccessState(
        granted = granted,
        permanentlyDenied = permanentlyDenied,
        request = { launcher.launch(LocalNetworkPermission.PERMISSION) },
        openSettings = { context.startActivity(appDetailsSettingsIntent(context)) }
    )
}

@Composable
private fun OnResumeEffect(action: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) action()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

private fun appDetailsSettingsIntent(context: Context): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts(PACKAGE_SCHEME, context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
