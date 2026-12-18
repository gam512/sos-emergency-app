package com.example.sossafe.core.di

import android.content.Context
import com.example.sossafe.BuildConfig
import com.example.sossafe.audio.AudioEvidenceCoordinator
import com.example.sossafe.audio.AudioEvidenceEncryptor
import com.example.sossafe.audio.SharedPrefsAudioEvidenceIndexStore
import com.example.sossafe.core.contract.AndroidPermissionGate
import com.example.sossafe.core.contract.AuthTokenProvider
import com.example.sossafe.core.contract.SecureAuthTokenProvider
import com.example.sossafe.core.contract.InMemorySosOutbox
import com.example.sossafe.core.contract.PermissionGate
import com.example.sossafe.core.contract.SosOutbox
import com.example.sossafe.data.remote.AuthApiService
import com.example.sossafe.data.remote.AuthInterceptor
import com.example.sossafe.data.remote.SosApiService
import com.example.sossafe.data.remote.TokenRefreshAuthenticator
import com.example.sossafe.data.repository.DefaultSosRepository
import com.example.sossafe.data.repository.SosRepository
import com.example.sossafe.location.LocationSettingsHelper
import com.example.sossafe.location.LocationSharingCoordinator
import com.example.sossafe.location.LocationTracker
import com.example.sossafe.messaging.SosNotificationHelper
import com.example.sossafe.messaging.SosRealtimeBus
import com.example.sossafe.messaging.SosSmsSender
import com.example.sossafe.security.AndroidKeystoreCryptoBox
import com.example.sossafe.security.PinManager
import com.example.sossafe.security.ProtectionSettingsStore
import com.example.sossafe.security.SharedPrefsEncryptedBlobStore
import com.example.sossafe.security.SharedPrefsProtectionSettingsStore
import com.example.sossafe.sensor.ProtectionRuntimeCoordinator
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import com.example.sossafe.data.remote.ContactApiService

/**
 * Container DI thủ công cho toàn ứng dụng (thay thế Hilt/Koin để giữ build gọn nhẹ trên AGP 9.3).
 *
 * Khi đồng đội hoàn thiện phần triển khai thật:
 * - Vũ Bảo thay [sosOutbox] bằng bản Room + WorkManager.
 * - Hồng Gấm / Vũ Bảo thay [authTokenProvider] bằng Encrypted DataStore.
 * - Chí Hải nối hàm xác thực PIN thật vào [permissionGate].
 */
interface AppContainer {
    val appContext: Context
    val apiBaseUrl: String
    val json: Json
    val okHttpClient: OkHttpClient
    val retrofit: Retrofit
    val authApiService: AuthApiService
    val contactApiService: ContactApiService
    val sosApiService: SosApiService
    val sosRepository: SosRepository
    val sosOutbox: SosOutbox
    val authTokenProvider: AuthTokenProvider
    val permissionGate: PermissionGate
    val locationTracker: LocationTracker
    val locationSettingsHelper: LocationSettingsHelper
    val locationSharingCoordinator: LocationSharingCoordinator
    val sosRealtimeBus: SosRealtimeBus
    val sosNotificationHelper: SosNotificationHelper
    val sosSmsSender: SosSmsSender
    val pinManager: PinManager
    val protectionSettingsStore: ProtectionSettingsStore
    val protectionRuntimeCoordinator: ProtectionRuntimeCoordinator
    val audioEvidenceEncryptor: AudioEvidenceEncryptor
    val audioEvidenceCoordinator: AudioEvidenceCoordinator
}

class DefaultAppContainer(
    context: Context,
    override val apiBaseUrl: String = BuildConfig.API_BASE_URL,
    override val sosOutbox: SosOutbox = InMemorySosOutbox(),
    override val authTokenProvider: AuthTokenProvider =
        SecureAuthTokenProvider(context),
    permissionGateOverride: PermissionGate? = null,
) : AppContainer {

    override val appContext: Context = context.applicationContext

    override val pinManager: PinManager by lazy {
        PinManager(
            blobStore = SharedPrefsEncryptedBlobStore(appContext),
            cryptoBox = AndroidKeystoreCryptoBox(AndroidKeystoreCryptoBox.DEFAULT_KEY_ALIAS),
        )
    }

    override val protectionSettingsStore: ProtectionSettingsStore by lazy {
        SharedPrefsProtectionSettingsStore(appContext)
    }

    override val permissionGate: PermissionGate =
        permissionGateOverride ?: AndroidPermissionGate(
            context = appContext,
            pinVerifier = { inputPin -> pinManager.verifyPin(inputPin) },
        )

    override val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = false
    }

    private val authOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    override val authApiService: AuthApiService by lazy {
        Retrofit.Builder()
            .baseUrl(apiBaseUrl)
            .client(authOkHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json; charset=UTF-8".toMediaType()))
            .build()
            .create(AuthApiService::class.java)
    }

    override val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor(authTokenProvider))
            .authenticator(TokenRefreshAuthenticator(authTokenProvider, authApiService))
            .applyDebugLogging()
            .build()
    }

    override val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(apiBaseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json; charset=UTF-8".toMediaType()))
            .build()
    }
    override val contactApiService: ContactApiService =
        retrofit.create(ContactApiService::class.java)

    override val sosApiService: SosApiService by lazy {
        retrofit.create(SosApiService::class.java)
    }

    override val sosRepository: SosRepository by lazy {
        DefaultSosRepository(
            apiService = sosApiService,
            sosOutbox = sosOutbox,
            json = json,
        )
    }

    override val locationTracker: LocationTracker by lazy {
        LocationTracker(
            context = appContext,
            permissionGate = permissionGate,
        )
    }

    override val locationSettingsHelper: LocationSettingsHelper by lazy {
        LocationSettingsHelper(appContext)
    }

    override val locationSharingCoordinator: LocationSharingCoordinator by lazy {
        LocationSharingCoordinator(
            appContext = appContext,
            locationTracker = locationTracker,
            permissionGate = permissionGate,
        )
    }

    override val sosRealtimeBus: SosRealtimeBus by lazy {
        SosRealtimeBus()
    }

    override val sosNotificationHelper: SosNotificationHelper by lazy {
        SosNotificationHelper(
            context = appContext,
            permissionGate = permissionGate,
        )
    }

    override val sosSmsSender: SosSmsSender by lazy {
        SosSmsSender(
            context = appContext,
            permissionGate = permissionGate,
        )
    }

    override val protectionRuntimeCoordinator: ProtectionRuntimeCoordinator by lazy {
        ProtectionRuntimeCoordinator(
            appContext = appContext,
            settingsStore = protectionSettingsStore,
        )
    }

    override val audioEvidenceEncryptor: AudioEvidenceEncryptor by lazy {
        AudioEvidenceEncryptor(
            cryptoBox = AndroidKeystoreCryptoBox(AndroidKeystoreCryptoBox.AUDIO_KEY_ALIAS),
        )
    }

    override val audioEvidenceCoordinator: AudioEvidenceCoordinator by lazy {
        AudioEvidenceCoordinator(
            appContext = appContext,
            permissionGate = permissionGate,
            settingsStore = protectionSettingsStore,
            indexStore = SharedPrefsAudioEvidenceIndexStore(appContext, json),
        )
    }
}
