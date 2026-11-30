package `in`.hridayan.ashell.shell.common.presentation.model

import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalAdbTcpIpDialogActionTest {

    @Test
    fun `TcpIpConnectFailed opens TcpIpUnavailableDialog with refused port`() {
        assertEquals(
            LocalAdbTcpIpDialogAction.ShowTcpIpUnavailable(refusedPort = TCP_PORT),
            WifiAdbEvent.TcpIpConnectFailed(TCP_PORT).toLocalAdbTcpIpAction()
        )
    }

    @Test
    fun `TcpIpUnavailable opens TcpIpUnavailableDialog without refused port`() {
        assertEquals(
            LocalAdbTcpIpDialogAction.ShowTcpIpUnavailable(refusedPort = null),
            WifiAdbEvent.TcpIpUnavailable.toLocalAdbTcpIpAction()
        )
    }

    @Test
    fun `other TCP events preserve existing dialog and toast actions`() {
        assertEquals(
            LocalAdbTcpIpDialogAction.ShowUsbDebuggingOff,
            WifiAdbEvent.UsbDebuggingOff.toLocalAdbTcpIpAction()
        )
        assertEquals(
            LocalAdbTcpIpDialogAction.ShowDeveloperOptionsOff,
            WifiAdbEvent.DeveloperOptionsOff.toLocalAdbTcpIpAction()
        )
        assertEquals(
            LocalAdbTcpIpDialogAction.ShowPolicyRestrictedToast,
            WifiAdbEvent.DebuggingRestrictedByPolicy.toLocalAdbTcpIpAction()
        )
        assertNull(WifiAdbEvent.DiscoverySessionMatched.toLocalAdbTcpIpAction())
    }

    private companion object {
        const val TCP_PORT = 5555
    }
}
