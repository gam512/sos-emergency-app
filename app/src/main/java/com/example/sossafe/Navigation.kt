package com.example.sossafe

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.example.sossafe.core.di.rememberAppContainer
import com.example.sossafe.core.di.rememberViewModelFactory
import com.example.sossafe.messaging.SosRealtimeEvent
import com.example.sossafe.security.ProtectionScoreCalculator
import com.example.sossafe.sensor.SosTriggerSource
import com.example.sossafe.sos.ReceiverViewModel
import com.example.sossafe.sos.SosEventDetailViewModel
import com.example.sossafe.sos.SosEventPhase
import com.example.sossafe.sos.SosViewModel
import com.example.sossafe.ui.screens.AddContactScreen
import com.example.sossafe.ui.screens.ContactsScreen
import com.example.sossafe.ui.screens.CountdownScreen
import com.example.sossafe.ui.screens.DisguiseCalculatorScreen
import com.example.sossafe.ui.screens.EmergencyTypeScreen
import com.example.sossafe.ui.screens.GesturesScreen
import com.example.sossafe.ui.screens.HistoryScreen
import com.example.sossafe.ui.screens.HomeScreen
import com.example.sossafe.ui.screens.LoginScreen
import com.example.sossafe.ui.screens.MapScreen
import com.example.sossafe.ui.screens.PermissionScreen
import com.example.sossafe.ui.screens.PinSetupScreen
import com.example.sossafe.ui.screens.ReceiverScreen
import com.example.sossafe.ui.screens.RegisterScreen
import com.example.sossafe.ui.screens.SentScreen
import com.example.sossafe.ui.screens.SettingsScreen
import com.example.sossafe.ui.screens.SosEventDetailScreen
import com.example.sossafe.ui.theme.SosColors

object Routes {
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val PERMISSION = "permission"

    const val HOME = "home"
    const val GESTURES = "gestures"
    const val MAP = "map"
    const val CONTACTS = "contacts"
    const val SETTINGS = "settings"

    const val HISTORY = "history"
    const val ADD_CONTACT = "add_contact"

    // Luồng SOS: chọn loại -> đếm ngược -> đã gửi
    const val EMERGENCY_TYPE = "emergency_type"
    const val COUNTDOWN = "countdown"
    const val SENT = "sent"

    // Màn hình bổ sung Nhiệm vụ 4: chi tiết người gửi & màn hình người nhận (FCM/SMS deep link)
    const val SOS_DETAIL = "sos_detail/{id}"
    const val RECEIVER = "receiver/{id}"

    // Màn hình bổ sung Thành viên 3 (Chí Hải): cài đặt PIN & giao diện ngụy trang
    const val PIN_SETUP = "pin_setup"
    const val DISGUISE = "disguise"

    fun sosDetailRoute(id: String): String = "sos_detail/$id"
    fun receiverRoute(id: String): String = "receiver/$id"
}

private data class NavTab(val route: String, val label: String, val icon: ImageVector)

private val navTabs = listOf(
    NavTab(Routes.HOME, "Trang chủ", Icons.Outlined.Home),
    NavTab(Routes.GESTURES, "Cử chỉ", Icons.Outlined.TouchApp),
    NavTab(Routes.MAP, "Bản đồ", Icons.Outlined.Map),
    NavTab(Routes.CONTACTS, "Liên hệ", Icons.Outlined.People),
    NavTab(Routes.SETTINGS, "Cài đặt", Icons.Outlined.Settings),
)

private fun NavController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun SosSafeApp(
    initialReceiverEventId: String? = null,
    initialGestureTrigger: SosTriggerSource? = null,
) {
    val nav = rememberNavController()
    val app = remember { AppState() }
    val activity = LocalContext.current as ComponentActivity
    val appContainer = rememberAppContainer()
    val locationCoordinator = appContainer.locationSharingCoordinator
    val locationSettingsHelper = appContainer.locationSettingsHelper
    val protectionSettings by appContainer.protectionSettingsStore.settings.collectAsState()
    val protectionRuntime by appContainer.protectionRuntimeCoordinator.runtimeState.collectAsState()
    val pinConfigState by appContainer.pinManager.state.collectAsState()
    val audioEvidenceState by appContainer.audioEvidenceCoordinator.state.collectAsState()
    val sosViewModel: SosViewModel = viewModel(
        viewModelStoreOwner = activity,
        factory = rememberViewModelFactory { container ->
            SosViewModel(
                sosRepository = container.sosRepository,
                sosOutbox = container.sosOutbox,
                locationSharingCoordinator = container.locationSharingCoordinator,
                sosSmsSender = container.sosSmsSender,
                sosRealtimeBus = container.sosRealtimeBus,
            )
        },
    )
    val sosState by sosViewModel.uiState.collectAsState()
    val liveLocation by locationCoordinator.state.collectAsState()
    val hasToken by appContainer.authTokenProvider.isLoggedIn().collectAsState(initial = false)
    var hasLoggedInSession by rememberSaveable { mutableStateOf(false) }
    var pendingDeepLinkEventId by rememberSaveable { mutableStateOf<String?>(null) }

    val isAuthenticated = hasToken || hasLoggedInSession

    LaunchedEffect(protectionSettings.countdownSeconds) {
        app.countdownSeconds = protectionSettings.countdownSeconds
    }

    // Tự động bắt đầu ghi âm bằng chứng (nếu đã đồng ý & có quyền Micro) khi SOS thật đi vào ACTIVE/QUEUED_OFFLINE
    LaunchedEffect(sosState.phase, sosState.activeEventId, sosState.isTestMode) {
        when (sosState.phase) {
            SosEventPhase.ACTIVE, SosEventPhase.QUEUED_OFFLINE -> {
                val activeId = sosState.activeEventId
                if (!activeId.isNullOrBlank() && !audioEvidenceState.isRecording) {
                    appContainer.audioEvidenceCoordinator.startRecordingForSosIfPermitted(
                        sosEventId = activeId,
                        isTestMode = sosState.isTestMode,
                    )
                }
            }
            SosEventPhase.ENDED, SosEventPhase.IDLE -> {
                if (audioEvidenceState.isRecording) {
                    appContainer.audioEvidenceCoordinator.stopRecording()
                }
            }
            else -> Unit
        }
    }

    fun openGestureCountdown() {
        sosViewModel.prepareNewSession(
            emergencyType = app.selectedType ?: EmergencyType.OTHER,
            recipients = app.selectedContacts(),
            isTestMode = app.testMode,
        )
        nav.navigate(Routes.COUNTDOWN) {
            launchSingleTop = true
        }
    }

    fun openReceiverOrQueueAfterLogin(eventId: String) {
        if (eventId == ReceiverViewModel.PREVIEW_EVENT_ID || isAuthenticated) {
            nav.navigate(Routes.receiverRoute(eventId)) {
                launchSingleTop = true
            }
        } else {
            pendingDeepLinkEventId = eventId
            nav.navigate(Routes.LOGIN) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(initialReceiverEventId) {
        if (!initialReceiverEventId.isNullOrBlank()) {
            openReceiverOrQueueAfterLogin(initialReceiverEventId)
        }
    }

    LaunchedEffect(initialGestureTrigger) {
        if (initialGestureTrigger != null) {
            openGestureCountdown()
        }
    }

    LaunchedEffect(appContainer.sosRealtimeBus, isAuthenticated) {
        appContainer.sosRealtimeBus.events.collect { event ->
            when (event) {
                is SosRealtimeEvent.OpenReceiverEvent -> openReceiverOrQueueAfterLogin(event.sosEventId)
                is SosRealtimeEvent.GestureSosTriggered -> openGestureCountdown()
                else -> Unit
            }
        }
    }

    LaunchedEffect(sosState.authRequired) {
        if (sosState.authRequired) {
            sosViewModel.consumeAuthRequired()
            nav.navigate(Routes.LOGIN) {
                launchSingleTop = true
            }
        }
    }

    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val showBottomBar = route == Routes.HISTORY || navTabs.any { it.route == route }

    Scaffold(
        containerColor = Color(0xFFE8ECF4),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                SosBottomBar(currentRoute = route) { nav.navigateTab(it) }
            }
        },
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (showBottomBar) Modifier else Modifier.navigationBarsPadding()),
        ) {
            NavHost(navController = nav, startDestination = Routes.LOGIN) {

                composable(Routes.LOGIN) {
                    LoginScreen(
                        onLogin = {
                            hasLoggedInSession = true
                            val targetEventId = pendingDeepLinkEventId
                            pendingDeepLinkEventId = null
                            nav.navigate(Routes.HOME) { popUpTo(Routes.LOGIN) { inclusive = true } }
                            if (!targetEventId.isNullOrBlank()) {
                                nav.navigate(Routes.receiverRoute(targetEventId)) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onGoRegister = { nav.navigate(Routes.REGISTER) },
                    )
                }
                composable(Routes.REGISTER) {
                    RegisterScreen(
                        onRegistered = {
                            hasLoggedInSession = true
                            nav.navigate(Routes.PERMISSION)
                        },
                        onGoLogin = { nav.popBackStack() },
                    )
                }
                composable(Routes.PERMISSION) {
                    PermissionScreen(
                        onDone = {
                            hasLoggedInSession = true
                            val targetEventId = pendingDeepLinkEventId
                            pendingDeepLinkEventId = null
                            nav.navigate(Routes.HOME) { popUpTo(Routes.LOGIN) { inclusive = true } }
                            if (!targetEventId.isNullOrBlank()) {
                                nav.navigate(Routes.receiverRoute(targetEventId)) {
                                    launchSingleTop = true
                                }
                            }
                        },
                    )
                }

                composable(Routes.HOME) {
                    HomeScreen(
                        app = app,
                        onSosActivated = {
                            app.selectedType = null
                            nav.navigate(Routes.EMERGENCY_TYPE)
                        },
                        onOpenHistory = { nav.navigate(Routes.HISTORY) },
                        onSeeAllContacts = { nav.navigateTab(Routes.CONTACTS) },
                        onAddContact = { nav.navigate(Routes.ADD_CONTACT) },
                    )
                }
                composable(Routes.GESTURES) {
                    GesturesScreen(
                        app = app,
                        protectionSettings = protectionSettings,
                        runtimeState = protectionRuntime,
                        onUpdateSettings = { transform ->
                            appContainer.protectionSettingsStore.update(transform)
                            appContainer.protectionRuntimeCoordinator.syncServiceWithSettings()
                        },
                        onTest = {
                            app.testMode = true
                            sosViewModel.prepareNewSession(
                                emergencyType = app.selectedType ?: EmergencyType.OTHER,
                                recipients = app.selectedContacts(),
                                isTestMode = true,
                            )
                            nav.navigate(Routes.COUNTDOWN)
                        },
                    )
                }
                composable(Routes.MAP) {
                    MapScreen(
                        app = app,
                        liveLocation = liveLocation,
                        locationSettingsHelper = locationSettingsHelper,
                        onRefreshLocation = { locationCoordinator.refreshOneShotLocation() },
                        onToggleSharing = { enable, consentGranted ->
                            if (enable) {
                                if (consentGranted) {
                                    locationCoordinator.recordConsent()
                                }
                                locationCoordinator.startLiveSharing(
                                    eventId = sosState.activeEventId,
                                    isTestMode = app.testMode,
                                )
                            } else {
                                locationCoordinator.stopLiveSharing()
                                locationCoordinator.revokeConsent()
                            }
                        },
                        onPreviewAsRelative = {
                            nav.navigate(Routes.receiverRoute(ReceiverViewModel.PREVIEW_EVENT_ID))
                        },
                    )
                }
                composable(Routes.CONTACTS) {
                    ContactsScreen(app = app, onAdd = { nav.navigate(Routes.ADD_CONTACT) })
                }
                composable(Routes.SETTINGS) {
                    val hasAudioPerm = appContainer.permissionGate.hasRecordAudioPermission()
                    val scoreBreakdown = ProtectionScoreCalculator.calculate(
                        settings = protectionSettings,
                        pinState = pinConfigState,
                        locationPermission = appContainer.permissionGate.locationPermissionLevel(),
                        hasNotificationPermission = appContainer.permissionGate.hasNotificationPermission(),
                        hasRecordAudioPermission = hasAudioPerm,
                        emergencyContactCount = app.contacts.size,
                    )
                    SettingsScreen(
                        protectionSettings = protectionSettings,
                        pinState = pinConfigState,
                        scoreBreakdown = scoreBreakdown,
                        audioState = audioEvidenceState,
                        hasRecordAudioPermission = hasAudioPerm,
                        onUpdateSettings = { transform ->
                            appContainer.protectionSettingsStore.update(transform)
                            appContainer.protectionRuntimeCoordinator.syncServiceWithSettings()
                        },
                        onOpenPinSetup = { nav.navigate(Routes.PIN_SETUP) },
                        onOpenDisguiseMode = { nav.navigate(Routes.DISGUISE) },
                        onDeleteAudioEvidence = { id ->
                            appContainer.audioEvidenceCoordinator.deleteEvidence(id)
                        },
                    )
                }
                composable(Routes.PIN_SETUP) {
                    PinSetupScreen(
                        pinState = pinConfigState,
                        onSavePins = { safe, confirmSafe, duress, confirmDuress ->
                            appContainer.pinManager.savePins(safe, confirmSafe, duress, confirmDuress)
                        },
                        onVerifyPin = { pin -> appContainer.permissionGate.verifyCancelPin(pin) },
                        onClearPins = { appContainer.pinManager.clearPins() },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(Routes.DISGUISE) {
                    DisguiseCalculatorScreen(
                        isPinConfigured = pinConfigState.hasSafePin,
                        onVerifyUnlockPin = { pin -> appContainer.permissionGate.verifyCancelPin(pin) },
                        onExitDisguise = {
                            appContainer.protectionSettingsStore.update { it.copy(disguiseModeEnabled = false) }
                            nav.popBackStack()
                        },
                    )
                }

                composable(Routes.HISTORY) {
                    HistoryScreen(
                        onOpenDetail = { eventId ->
                            nav.navigate(Routes.sosDetailRoute(eventId))
                        },
                    )
                }
                composable(Routes.ADD_CONTACT) {
                    AddContactScreen(app = app, onClose = { nav.popBackStack() })
                }

                composable(Routes.EMERGENCY_TYPE) {
                    EmergencyTypeScreen(
                        app = app,
                        liveLocation = liveLocation,
                        locationSettingsHelper = locationSettingsHelper,
                        onRefreshLocation = { locationCoordinator.refreshOneShotLocation() },
                        onGrantLocationConsent = { locationCoordinator.recordConsent() },
                        onContinue = {
                            sosViewModel.prepareNewSession(
                                emergencyType = app.selectedType ?: EmergencyType.OTHER,
                                recipients = app.selectedContacts(),
                                isTestMode = app.testMode,
                            )
                            nav.navigate(Routes.COUNTDOWN)
                        },
                    )
                }
                composable(Routes.COUNTDOWN) {
                    CountdownScreen(
                        app = app,
                        sosState = sosState,
                        isPinConfigured = pinConfigState.hasSafePin,
                        verifyPin = { pin -> appContainer.permissionGate.verifyCancelPin(pin) },
                        onFinished = {
                            sosViewModel.triggerCreateSos(
                                emergencyType = app.selectedType ?: EmergencyType.OTHER,
                                recipients = app.selectedContacts(),
                                isTestMode = app.testMode,
                            )
                            nav.navigate(Routes.SENT) { popUpTo(Routes.HOME) }
                        },
                        onCancelled = {
                            sosViewModel.cancelBeforeSend()
                            nav.popBackStack(Routes.HOME, false)
                        },
                        onDuressCancel = {
                            // SD12: PIN ép buộc → đóng màn hình như đã hủy nhưng vẫn gửi SOS ngầm
                            sosViewModel.triggerCreateSos(
                                emergencyType = app.selectedType ?: EmergencyType.OTHER,
                                recipients = app.selectedContacts(),
                                isTestMode = app.testMode,
                            )
                            nav.popBackStack(Routes.HOME, false)
                        },
                    )
                }
                composable(Routes.SENT) {
                    SentScreen(
                        app = app,
                        sosState = sosState,
                        liveLocation = liveLocation,
                        locationSettingsHelper = locationSettingsHelper,
                        audioState = audioEvidenceState,
                        isPinConfigured = pinConfigState.hasSafePin,
                        verifyPin = { pin -> appContainer.permissionGate.verifyCancelPin(pin) },
                        onRefreshLocation = { locationCoordinator.refreshOneShotLocation() },
                        onRetrySos = { sosViewModel.retryCreateSos() },
                        onOpenDetail = { eventId ->
                            nav.navigate(Routes.sosDetailRoute(eventId))
                        },
                        onCancel = {
                            appContainer.audioEvidenceCoordinator.stopRecording()
                            sosViewModel.endActiveSos(reason = "USER_SAFE") {
                                nav.popBackStack(Routes.HOME, false)
                            }
                        },
                        onDuressCancel = {
                            // SD12: Hiển thị như đã hủy (quay về Trang chủ), KHÔNG dừng SOS / GPS / ghi âm
                            nav.popBackStack(Routes.HOME, false)
                        },
                    )
                }
                composable(
                    route = Routes.SOS_DETAIL,
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    val eventId = entry.arguments?.getString("id").orEmpty()
                    val detailVm: SosEventDetailViewModel = viewModel(
                        factory = rememberViewModelFactory { container ->
                            SosEventDetailViewModel(
                                eventId = eventId,
                                sosRepository = container.sosRepository,
                                locationSharingCoordinator = container.locationSharingCoordinator,
                                sosRealtimeBus = container.sosRealtimeBus,
                                activeSessionFallback = sosState,
                            )
                        },
                    )
                    val detailState by detailVm.uiState.collectAsState()

                    LaunchedEffect(detailState.authRequired) {
                        if (detailState.authRequired) {
                            detailVm.consumeAuthRequired()
                            nav.navigate(Routes.LOGIN) { launchSingleTop = true }
                        }
                    }

                    SosEventDetailScreen(
                        uiState = detailState,
                        liveLocation = liveLocation,
                        isPinConfigured = pinConfigState.hasSafePin,
                        verifyPin = { pin -> appContainer.permissionGate.verifyCancelPin(pin) },
                        onBack = { nav.popBackStack() },
                        onRefresh = { detailVm.refresh() },
                        onConfirmEndSos = {
                            appContainer.audioEvidenceCoordinator.stopRecording()
                            detailVm.endEvent(reason = "USER_SAFE")
                        },
                        onDuressEndSos = {
                            // SD12: Quay về màn hình trước như đã hủy nhưng giữ SOS tiếp tục chạy ngầm
                            nav.popBackStack(Routes.HOME, false)
                        },
                    )
                }
                composable(
                    route = Routes.RECEIVER,
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    deepLinks = listOf(
                        navDeepLink { uriPattern = "sossafe://receiver/{id}" },
                        navDeepLink { uriPattern = "https://sossafe.app/sos/{id}" },
                    ),
                ) { entry ->
                    val eventId = entry.arguments?.getString("id").orEmpty()
                    val receiverVm: ReceiverViewModel = viewModel(
                        factory = rememberViewModelFactory { container ->
                            ReceiverViewModel(
                                eventId = eventId,
                                sosRepository = container.sosRepository,
                                sosRealtimeBus = container.sosRealtimeBus,
                                previewLocationSnapshot = liveLocation,
                            )
                        },
                    )
                    val receiverState by receiverVm.uiState.collectAsState()

                    LaunchedEffect(receiverState.authRequired) {
                        if (receiverState.authRequired) {
                            receiverVm.consumeAuthRequired()
                            pendingDeepLinkEventId = eventId
                            nav.navigate(Routes.LOGIN) { launchSingleTop = true }
                        }
                    }

                    ReceiverScreen(
                        app = app,
                        uiState = receiverState,
                        onBack = { nav.popBackStack() },
                        onRefresh = { receiverVm.refresh() },
                        onAcknowledge = { receiverVm.acknowledge() },
                    )
                }
            }
        }
    }
}

@Composable
private fun SosBottomBar(currentRoute: String?, onSelect: (String) -> Unit) {
    NavigationBar(containerColor = Color.White) {
        navTabs.forEach { tab ->
            NavigationBarItem(
                selected = currentRoute == tab.route,
                onClick = { onSelect(tab.route) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label, fontSize = 12.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = SosColors.Navy,
                    selectedTextColor = SosColors.Navy,
                    unselectedIconColor = SosColors.Muted,
                    unselectedTextColor = SosColors.Muted,
                    indicatorColor = Color.Transparent,
                ),
            )
        }
    }
}
