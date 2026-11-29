package `in`.hridayan.ashell.shell.common.presentation.components.card

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.hridayan.ashell.core.presentation.components.card.IconWithTextCard
import `in`.hridayan.ashell.core.presentation.components.haptic.withHaptic
import `in`.hridayan.ashell.core.presentation.components.text.AutoResizeableText
import `in`.hridayan.ashell.core.resources.R

@Composable
fun LocalNetworkAccessRequestCard(
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buttonLabel = if (permanentlyDenied) R.string.open_settings else R.string.grant
    val messageRes = if (permanentlyDenied) {
        R.string.local_network_access_denied
    } else {
        R.string.local_network_access_message
    }
    val iconRes = if (permanentlyDenied) R.drawable.ic_open_in_new else R.drawable.ic_shield

    IconWithTextCard(
        modifier = modifier,
        icon = painterResource(R.drawable.ic_shield),
        text = stringResource(messageRes),
        content = {
            Button(
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                onClick = withHaptic {
                    if (permanentlyDenied) onOpenSettings() else onRequestPermission()
                }
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(10.dp))
                AutoResizeableText(
                    text = stringResource(buttonLabel),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    )
}
