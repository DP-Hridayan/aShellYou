package `in`.hridayan.ashell.shell.common.presentation.components.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import `in`.hridayan.ashell.core.presentation.permission.LocalNetworkAccessState
import `in`.hridayan.ashell.core.presentation.permission.rememberLocalNetworkAccess

@Stable
class LocalNetworkGate internal constructor(
    val state: LocalNetworkAccessState,
    private val requestAndRun: (() -> Unit) -> Unit
) {
    fun runOrPrompt(action: () -> Unit) {
        if (state.granted) {
            action()
        } else {
            requestAndRun(action)
        }
    }
}

@Composable
fun rememberLocalNetworkGate(): LocalNetworkGate {
    var showDialog by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val localNetwork = rememberLocalNetworkAccess { granted ->
        if (!granted) {
            pendingAction = null
        }
    }

    LaunchedEffect(localNetwork.granted) {
        if (localNetwork.granted && pendingAction != null) {
            showDialog = false
            val action = pendingAction
            pendingAction = null
            action?.invoke()
        }
    }

    if (showDialog) {
        GrantLocalNetworkAccessDialog(
            permanentlyDenied = localNetwork.permanentlyDenied,
            onDismiss = {
                showDialog = false
                pendingAction = null
            },
            onConfirm = {
                showDialog = false
                if (localNetwork.permanentlyDenied) {
                    localNetwork.openSettings()
                } else {
                    localNetwork.request()
                }
            }
        )
    }

    return remember(localNetwork) {
        LocalNetworkGate(
            state = localNetwork,
            requestAndRun = { action ->
                pendingAction = action
                showDialog = true
            }
        )
    }
}
