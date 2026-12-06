package `in`.hridayan.ashell.internetadb.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannel
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceChannelNames
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShell
import `in`.hridayan.ashell.core.common.domain.model.ExternalDeviceShellNames
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbRepository
import `in`.hridayan.ashell.core.common.domain.repository.InternetAdbTrustedPeerRepository
import `in`.hridayan.ashell.internetadb.data.channel.InternetAdbDeviceChannel
import `in`.hridayan.ashell.internetadb.data.channel.InternetAdbOtherDeviceShell
import `in`.hridayan.ashell.internetadb.data.crypto.AndroidDeviceIdentityStore
import `in`.hridayan.ashell.internetadb.data.local.TrustedPeerDao
import `in`.hridayan.ashell.internetadb.data.local.TrustedPeerDatabase
import `in`.hridayan.ashell.internetadb.data.repository.InternetAdbRepositoryImpl
import `in`.hridayan.ashell.internetadb.data.repository.TrustedPeerRepositoryImpl
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpController
import `in`.hridayan.ashell.internetadb.data.session.HostTcpIpHelper
import `in`.hridayan.ashell.internetadb.data.transport.relay.KtorWebSocketTransport
import `in`.hridayan.ashell.internetadb.domain.repository.InternetAdbLiveHealthProbe
import `in`.hridayan.ashell.internetadb.domain.transport.DeviceIdentityStore
import io.ktor.client.HttpClient
import javax.inject.Named
import javax.inject.Singleton

private const val TRUSTED_PEER_DB_NAME = "internet_adb_trusted_peers.db"
internal const val INTERNET_ADB_RELAY_CLIENT = "internetAdbRelayHttpClient"

@Module
@InstallIn(SingletonComponent::class)
abstract class InternetAdbBindModule {

    @Binds
    @Singleton
    abstract fun bindInternetAdbRepository(impl: InternetAdbRepositoryImpl): InternetAdbRepository

    @Binds
    @Singleton
    abstract fun bindTrustedPeerRepository(
        impl: TrustedPeerRepositoryImpl
    ): InternetAdbTrustedPeerRepository

    @Binds
    @Singleton
    abstract fun bindIdentityStore(impl: AndroidDeviceIdentityStore): DeviceIdentityStore

    @Binds
    @Singleton
    @Named(ExternalDeviceChannelNames.INTERNET_ADB)
    abstract fun bindInternetAdbChannel(impl: InternetAdbDeviceChannel): ExternalDeviceChannel

    @Binds
    @Singleton
    @Named(ExternalDeviceShellNames.INTERNET_ADB)
    abstract fun bindInternetAdbShell(impl: InternetAdbOtherDeviceShell): ExternalDeviceShell

    @Binds
    @Singleton
    abstract fun bindHostTcpIpController(impl: HostTcpIpHelper): HostTcpIpController

    @Binds
    @Singleton
    abstract fun bindLiveHealthProbe(impl: InternetAdbRepositoryImpl): InternetAdbLiveHealthProbe
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE trusted_internet_peers ADD COLUMN lastRoomId TEXT NOT NULL DEFAULT ''")
    }
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val createTable = "CREATE TABLE IF NOT EXISTS trusted_internet_peers_new (" +
            "peerId TEXT NOT NULL PRIMARY KEY, peerPublicKeyBase64 TEXT NOT NULL, " +
            "deviceName TEXT NOT NULL, model TEXT NOT NULL, androidVersion TEXT NOT NULL, " +
            "serialNumber TEXT, relayUrl TEXT NOT NULL, transportPreference TEXT NOT NULL, " +
            "lastConnectedAt INTEGER NOT NULL, lastSessionId TEXT NOT NULL)"
        val copyRows = "INSERT INTO trusted_internet_peers_new (" +
            "peerId, peerPublicKeyBase64, deviceName, model, androidVersion, serialNumber, " +
            "relayUrl, transportPreference, lastConnectedAt, lastSessionId) SELECT " +
            "peerId, peerPublicKeyBase64, deviceName, model, androidVersion, serialNumber, " +
            "relayUrl, transportPreference, lastConnectedAt, lastRoomId FROM trusted_internet_peers"
        db.execSQL(createTable)
        db.execSQL(copyRows)
        db.execSQL("DROP TABLE trusted_internet_peers")
        db.execSQL("ALTER TABLE trusted_internet_peers_new RENAME TO trusted_internet_peers")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object InternetAdbProvideModule {

    @Provides
    @Singleton
    fun provideTrustedPeerDatabase(@ApplicationContext context: Context): TrustedPeerDatabase =
        Room.databaseBuilder(context, TrustedPeerDatabase::class.java, TRUSTED_PEER_DB_NAME)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideTrustedPeerDao(database: TrustedPeerDatabase): TrustedPeerDao =
        database.trustedPeerDao()

    @Provides
    @Singleton
    @Named(INTERNET_ADB_RELAY_CLIENT)
    fun provideRelayHttpClient(): HttpClient = KtorWebSocketTransport.createHttpClient()
}
