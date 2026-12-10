package `in`.hridayan.ashell.core.common.domain.model

/** Hilt `@Named` qualifiers for the [ExternalDeviceChannel] of each [ExternalDeviceTransport]. */
object ExternalDeviceChannelNames {
    const val OTG = "otgChannel"
    const val WIFI_ADB = "wifiAdbChannel"
    const val INTERNET_ADB = "internetAdbChannel"
}

/** Hilt `@Named` qualifiers for the [ExternalDeviceShell] of each [ExternalDeviceTransport]. */
object ExternalDeviceShellNames {
    const val OTG = "otg"
    const val WIFI_ADB = "wifiAdb"
    const val INTERNET_ADB = "internetAdb"
}
