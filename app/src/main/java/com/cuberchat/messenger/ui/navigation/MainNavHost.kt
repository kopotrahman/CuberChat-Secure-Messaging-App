package com.cuberchat.messenger.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.chat.ChatScreen
import com.cuberchat.messenger.ui.chats.ChatsScreen
import com.cuberchat.messenger.ui.contacts.ContactsScreen
import com.cuberchat.messenger.ui.privacy.ChangePinScreen
import com.cuberchat.messenger.ui.privacy.ChatVisibilityScreen
import com.cuberchat.messenger.ui.privacy.PrivacyScreen
import com.cuberchat.messenger.ui.profile.ProfileScreen
import com.cuberchat.messenger.ui.safety.SafetyNumberScreen
import com.cuberchat.messenger.ui.theme.CipherColors
import kotlin.reflect.KClass
import kotlinx.serialization.Serializable

@Serializable data object ChatsRoute
@Serializable data object ContactsRoute
@Serializable data object PrivacyRoute
@Serializable data object ChangePinRoute
@Serializable data object ProfileRoute
@Serializable data object ChatVisibilityRoute

/** Property names are read from SavedStateHandle by the destination ViewModels. */
@Serializable data class ChatRoute(val peerId: String)
@Serializable data class SafetyNumberRoute(val peerId: String)

private enum class Tab(val route: Any, val routeClass: KClass<*>, @param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    Chats(ChatsRoute, ChatsRoute::class, R.drawable.ic_lock, R.string.tab_chats),
    Contacts(ContactsRoute, ContactsRoute::class, R.drawable.ic_person, R.string.tab_contacts),
    Privacy(PrivacyRoute, PrivacyRoute::class, R.drawable.ic_shield, R.string.tab_privacy),
}

/** The unlocked app: three tabs plus chat, safety-number, profile, change-PIN and chat visibility screens. */
@Composable
fun MainNavHost() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val showTabs = Tab.entries.any { tab -> destination?.hasRoute(tab.routeClass) == true }

    Scaffold(
        containerColor = CipherColors.Canvas,
        bottomBar = {
            if (showTabs) {
                NavigationBar(containerColor = CipherColors.ContainerLow) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = destination?.hasRoute(tab.routeClass) == true,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CipherColors.EmeraldBright,
                                selectedTextColor = CipherColors.EmeraldBright,
                                indicatorColor = CipherColors.Emerald.copy(alpha = 0.15f),
                                unselectedIconColor = CipherColors.TextMuted,
                                unselectedTextColor = CipherColors.TextMuted,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(navController, startDestination = ChatsRoute, modifier = Modifier.padding(padding)) {
            val openChat: (String) -> Unit = { peerId -> navController.navigate(ChatRoute(peerId)) }
            composable<ChatsRoute> {
                ChatsScreen(onOpenChat = openChat, onNewChat = { navController.navigate(ContactsRoute) })
            }
            composable<ContactsRoute> { ContactsScreen(onOpenChat = openChat) }
            composable<PrivacyRoute> {
                PrivacyScreen(
                    onEditProfile = { navController.navigate(ProfileRoute) },
                    onChangePin = { navController.navigate(ChangePinRoute) },
                    onChatVisibility = { navController.navigate(ChatVisibilityRoute) },
                )
            }
            composable<ProfileRoute> { ProfileScreen(onBack = { navController.popBackStack() }) }
            composable<ChangePinRoute> { ChangePinScreen(onDone = { navController.popBackStack() }) }
            composable<ChatVisibilityRoute> { ChatVisibilityScreen(onBack = { navController.popBackStack() }) }
            composable<ChatRoute> {
                ChatScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSafetyNumber = { peerId -> navController.navigate(SafetyNumberRoute(peerId)) },
                )
            }
            composable<SafetyNumberRoute> { SafetyNumberScreen(onBack = { navController.popBackStack() }) }
        }
    }
}
