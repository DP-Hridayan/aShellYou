package `in`.hridayan.ashell.shell.common.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShell
import `in`.hridayan.ashell.core.common.domain.repository.OtgRepository
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.common.domain.repository.TcpIpAdbRepository
import `in`.hridayan.ashell.shell.common.data.adb.PmHelperDeployer
import `in`.hridayan.ashell.shell.common.data.repository.ShellRepositoryImpl
import `in`.hridayan.ashell.shell.common.data.shell.OtgDeviceShell
import `in`.hridayan.ashell.shell.common.data.shell.WifiAdbOtherDeviceShell
import `in`.hridayan.ashell.shell.common.data.shell.WifiAdbOwnDeviceShell
import `in`.hridayan.ashell.shell.fastboot.data.repository.FastbootRepositoryImpl
import `in`.hridayan.ashell.shell.fastboot.domain.repository.FastbootRepository
import `in`.hridayan.ashell.shell.local_adb_shell.data.shell.ShellCommandExecutor
import `in`.hridayan.ashell.shell.local_adb_shell.data.shizuku.ShizukuPermissionHandler
import `in`.hridayan.ashell.shell.otg_adb_shell.data.repository.OtgRepositoryImpl
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.AdbHostCommandExecutor
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.executor.AdbServiceExecutor
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.local.database.WifiAdbDeviceDao
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.repository.AdbTcpIpGatewayImpl
import `in`.hridayan.ashell.shell.wifi_adb_shell.data.repository.WifiAdbRepositoryImpl
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.repository.AdbTcpIpGateway
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.repository.WifiAdbRepository
import `in`.hridayan.ashell.shell.wifi_adb_shell.domain.usecase.ParseAdbCommandUseCase
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ShellModule {
    @Provides
    fun provideShellRepository(
        shellCommandExecutor: ShellCommandExecutor,
        shizukuPermissionHandler: ShizukuPermissionHandler,
        @ApplicationContext context: Context
    ): ShellRepository =
        ShellRepositoryImpl(shellCommandExecutor, shizukuPermissionHandler, context)

    @Provides
    @Singleton
    fun provideOtgRepository(
        @ApplicationContext context: Context,
        pmHelperDeployer: PmHelperDeployer
    ): OtgRepository {
        return OtgRepositoryImpl(context, pmHelperDeployer)
    }

    @Provides
    @Singleton
    fun provideWifiAdbRepositoryImpl(
        @ApplicationContext context: Context,
        deviceDao: WifiAdbDeviceDao,
        parseAdbCommandUseCase: ParseAdbCommandUseCase,
        pmHelperDeployer: PmHelperDeployer
    ): WifiAdbRepositoryImpl = WifiAdbRepositoryImpl(
        context = context,
        deviceDao = deviceDao,
        parseAdbCommandUseCase = parseAdbCommandUseCase,
        adbServiceExecutor = AdbServiceExecutor(context),
        adbHostCommandExecutor = AdbHostCommandExecutor(context),
        pmHelperDeployer = pmHelperDeployer
    )

    @Provides
    @Singleton
    fun provideWifiAdbRepository(impl: WifiAdbRepositoryImpl): WifiAdbRepository = impl

    @Provides
    fun provideAdbTcpIpGateway(impl: AdbTcpIpGatewayImpl): AdbTcpIpGateway = impl

    @Provides
    @Singleton
    fun provideTcpIpAdbRepository(impl: WifiAdbRepositoryImpl): TcpIpAdbRepository = impl

    @Provides
    @Singleton
    fun provideFastbootRepository(@ApplicationContext context: Context): FastbootRepository {
        return FastbootRepositoryImpl(context)
    }

    @Provides
    @Singleton
    @Named("otg")
    fun provideOtgDeviceShell(impl: OtgDeviceShell): ExternalDeviceShell = impl

    @Provides
    @Singleton
    @Named("wifiAdb")
    fun provideWifiAdbOtherDeviceShell(impl: WifiAdbOtherDeviceShell): ExternalDeviceShell = impl

    @Provides
    @Singleton
    @Named("wifiAdbOwn")
    fun provideWifiAdbOwnDeviceShell(impl: WifiAdbOwnDeviceShell): ExternalDeviceShell = impl
}
