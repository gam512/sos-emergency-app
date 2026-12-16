package com.example.sossafe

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.sossafe.ui.screens.AddContactScreen
import com.example.sossafe.ui.screens.ContactsScreen
import com.example.sossafe.ui.screens.CountdownScreen
import com.example.sossafe.ui.screens.EmergencyTypeScreen
import com.example.sossafe.ui.screens.GesturesScreen
import com.example.sossafe.ui.screens.HistoryScreen
import com.example.sossafe.ui.screens.HomeScreen
import com.example.sossafe.ui.screens.LoginScreen
import com.example.sossafe.ui.screens.MapScreen
import com.example.sossafe.ui.screens.PermissionScreen
import com.example.sossafe.ui.screens.RegisterScreen
import com.example.sossafe.ui.screens.SentScreen
import com.example.sossafe.ui.screens.SettingsScreen
import com.example.sossafe.ui.theme.SosColors
import com.example.sossafe.ui.viewmodel.ContactsViewModel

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
fun SosSafeApp(contactsViewModel: ContactsViewModel) {
    val nav = rememberNavController()
    val app = remember { AppState() }
    val contacts by contactsViewModel.contacts.collectAsState()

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
                            nav.navigate(Routes.HOME) { popUpTo(Routes.LOGIN) { inclusive = true } }
                        },
                        onGoRegister = { nav.navigate(Routes.REGISTER) },
                    )
                }
                composable(Routes.REGISTER) {
                    RegisterScreen(
                        onRegistered = { nav.navigate(Routes.PERMISSION) },
                        onGoLogin = { nav.popBackStack() },
                    )
                }
                composable(Routes.PERMISSION) {
                    PermissionScreen(
                        onDone = {
                            nav.navigate(Routes.HOME) { popUpTo(Routes.LOGIN) { inclusive = true } }
                        },
                    )
                }

                composable(Routes.HOME) {
                    HomeScreen(
                        app = app,
                        contacts = contacts,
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
                        onTest = {
                            app.testMode = true
                            nav.navigate(Routes.COUNTDOWN)
                        },
                    )
                }
                composable(Routes.MAP) { MapScreen(contacts) }
                composable(Routes.CONTACTS) {
                    ContactsScreen(contacts = contacts, onAdd = { nav.navigate(Routes.ADD_CONTACT) })
                }
                composable(Routes.SETTINGS) { SettingsScreen() }

                composable(Routes.HISTORY) { HistoryScreen() }
                composable(Routes.ADD_CONTACT) {
                    AddContactScreen(
                        onSave = { contact, makeDefault -> contactsViewModel.addContact(contact, makeDefault) },
                        onClose = { nav.popBackStack() },
                    )
                }

                composable(Routes.EMERGENCY_TYPE) {
                    EmergencyTypeScreen(app = app, onContinue = { nav.navigate(Routes.COUNTDOWN) })
                }
                composable(Routes.COUNTDOWN) {
                    CountdownScreen(
                        app = app,
                        onFinished = {
                            nav.navigate(Routes.SENT) { popUpTo(Routes.HOME) }
                        },
                        onCancelled = { nav.popBackStack(Routes.HOME, false) },
                    )
                }
                composable(Routes.SENT) {
                    SentScreen(app = app, onCancel = { nav.popBackStack(Routes.HOME, false) })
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
