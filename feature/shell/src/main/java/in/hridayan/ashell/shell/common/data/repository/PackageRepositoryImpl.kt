package `in`.hridayan.ashell.shell.common.data.repository

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShell
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShellNames
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceTransport
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbConnection
import `in`.hridayan.ashell.core.common.domain.model.internetadb.InternetAdbState
import `in`.hridayan.ashell.core.common.domain.model.otg.OtgConnection
import `in`.hridayan.ashell.core.common.domain.model.otg.OtgState
import `in`.hridayan.ashell.core.common.domain.model.wifiadb.WifiAdbConnection
import `in`.hridayan.ashell.shell.common.data.parser.RemotePackageParser
import `in`.hridayan.ashell.shell.common.domain.model.PackageInfo
import `in`.hridayan.ashell.shell.common.domain.repository.PackageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

private const val REMOTE_TIMEOUT_MS = 10_000L

@Singleton
class PackageRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Named("otg") private val otgShell: ExternalDeviceShell,
    @param:Named("wifiAdb") private val wifiAdbShell: ExternalDeviceShell,
    @param:Named(ExternalDeviceShellNames.INTERNET_ADB) private val internetAdbShell: ExternalDeviceShell,
    private val remotePackageParser: RemotePackageParser
) : PackageRepository {

    private data class TransportCache(val key: String, val packages: List<PackageInfo>)

    private val localMutex = Mutex()
    private var cachedPackages: List<PackageInfo>? = null

    private val remoteMutex = Mutex()
    private val transportCaches = mutableMapOf<ExternalDeviceTransport, TransportCache>()

    override suspend fun getInstalledPackages(): List<PackageInfo> = localMutex.withLock {
        cachedPackages ?: loadPackages().also { cachedPackages = it }
    }

    override suspend fun refreshPackages() = localMutex.withLock {
        cachedPackages = loadPackages()
    }

    override suspend fun getPackagesForTransport(transport: ExternalDeviceTransport): List<PackageInfo> =
        remoteMutex.withLock {
            getPackagesForTransportLocked(transport)
        }

    override suspend fun refreshPackagesForTransport(transport: ExternalDeviceTransport) =
        remoteMutex.withLock {
            transportCaches.remove(transport)
            getPackagesForTransportLocked(transport)
            Unit
        }

    private suspend fun getPackagesForTransportLocked(transport: ExternalDeviceTransport): List<PackageInfo> {
        val deviceKey = currentDeviceKey(transport) ?: return emptyList()
        val existing = transportCaches[transport]
        if (existing != null && existing.key == deviceKey) {
            return existing.packages
        }
        val shell = shellFor(transport)
        val packages = fetchRemotePackages(shell)
        if (packages.isNotEmpty()) {
            transportCaches[transport] = TransportCache(deviceKey, packages)
        }
        return packages
    }

    private fun shellFor(transport: ExternalDeviceTransport): ExternalDeviceShell = when (transport) {
        ExternalDeviceTransport.OTG -> otgShell
        ExternalDeviceTransport.WIFI_ADB -> wifiAdbShell
        ExternalDeviceTransport.INTERNET_ADB -> internetAdbShell
    }

    private fun currentDeviceKey(transport: ExternalDeviceTransport): String? = when (transport) {
        ExternalDeviceTransport.OTG -> otgDeviceKey()
        ExternalDeviceTransport.WIFI_ADB -> wifiDeviceKey()
        ExternalDeviceTransport.INTERNET_ADB -> internetDeviceKey()
    }

    private fun otgDeviceKey(): String? {
        val state = OtgConnection.currentState
        return if (state is OtgState.Connected && otgShell.isConnected) state.deviceName else null
    }

    private fun wifiDeviceKey(): String? {
        val device = WifiAdbConnection.currentDevice.value
        val valid = device != null && !device.isOwnDevice && wifiAdbShell.isConnected
        return if (valid) device.id else null
    }

    private fun internetDeviceKey(): String? {
        val device = InternetAdbConnection.currentDevice.value
        val connected = InternetAdbConnection.currentState is InternetAdbState.Connected &&
            internetAdbShell.isConnected
        return if (connected && device != null) device.serialNumber ?: device.peerId else null
    }

    private suspend fun fetchRemotePackages(shell: ExternalDeviceShell): List<PackageInfo> =
        withContext(Dispatchers.IO) {
            try {
                val lines = withTimeoutOrNull(REMOTE_TIMEOUT_MS) {
                    shell.execute(remotePackageParser.fetchCommand).toList()
                }.orEmpty()
                remotePackageParser.parse(lines)
            } catch (_: Exception) {
                emptyList()
            }
        }

    private suspend fun loadPackages(): List<PackageInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)

        apps.map { app ->
            val isSystemApp = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            PackageInfo(
                packageName = app.packageName,
                isSystemApp = isSystemApp
            )
        }.sortedBy { it.packageName }
    }
}
