package com.roamly.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.roamly.app.ui.events.EventsScreen
import com.roamly.app.ui.map.TripMapScreen
import com.roamly.app.R
import com.roamly.app.model.SessionState
import com.roamly.app.ui.aiplan.AiTripPlanScreen
import com.roamly.app.ui.auth.ForgotPasswordScreen
import com.roamly.app.ui.auth.LoginScreen
import com.roamly.app.ui.auth.RegisterScreen
import com.roamly.app.ui.auth.ResetPasswordScreen
import com.roamly.app.ui.home.HomeScreen
import com.roamly.app.ui.profile.EditProfileScreen
import com.roamly.app.ui.profile.InterestsScreen
import com.roamly.app.ui.profile.ProfileScreen
import com.roamly.app.ui.profile.ProfileViewModel
import com.roamly.app.ui.components.MainTab
import com.roamly.app.ui.trips.CreateTripScreen
import com.roamly.app.ui.trips.EditTripScreen
import com.roamly.app.ui.trips.TripDetailsScreen
import com.roamly.app.ui.trips.TripEvents
import com.roamly.app.ui.trips.TripsScreen
import com.roamly.app.ui.welcome.WelcomeScreen

@Composable
fun RoamlyNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    sessionViewModel: SessionViewModel = hiltViewModel(),
) {
    val sessionState by sessionViewModel.sessionState.collectAsStateWithLifecycle()
    val recoveryLinkState by sessionViewModel.recoveryLinkState.collectAsStateWithLifecycle()

    // Wait for the stored session to be restored so a signed-in user never sees the auth screens.
    if (sessionState == SessionState.Loading) {
        LoadingOverlay(modifier)
        return
    }

    val startDestination: RoamlyRoute = remember {
        when (sessionState) {
            SessionState.SignedIn -> RoamlyRoute.Home
            SessionState.PasswordRecovery -> RoamlyRoute.ResetPassword
            else -> RoamlyRoute.Welcome
        }
    }

    // The session is the single source of truth: signing in/up lands on Home, a password reset link
    // lands on ResetPassword, signing out (or losing the session) returns to Welcome/Login.
    // Each clears the back stack.
    LaunchedEffect(sessionState) {
        val current = navController.currentDestination
        // Screens that require a regular signed-in session.
        val onSignedInScreen = current != null && (
            current.hasRoute<RoamlyRoute.Home>() ||
                current.hasRoute<RoamlyRoute.Profile>() ||
                current.hasRoute<RoamlyRoute.EditProfile>() ||
                current.hasRoute<RoamlyRoute.Interests>() ||
                current.hasRoute<RoamlyRoute.Trips>() ||
                current.hasRoute<RoamlyRoute.CreateTrip>() ||
                current.hasRoute<RoamlyRoute.TripDetails>() ||
                current.hasRoute<RoamlyRoute.EditTrip>() ||
                current.hasRoute<RoamlyRoute.AiTripPlan>() ||
                current.hasRoute<RoamlyRoute.TripMap>() ||
                current.hasRoute<RoamlyRoute.EventsList>() ||
                current.hasRoute<RoamlyRoute.Expenses>() ||
                current.hasRoute<RoamlyRoute.Buddies>() ||
                current.hasRoute<RoamlyRoute.Conversations>() ||
                current.hasRoute<RoamlyRoute.Chat>() ||
                current.hasRoute<RoamlyRoute.Assistant>() ||
                current.hasRoute<RoamlyRoute.Settings>()
            )
        val onResetPassword = current?.hasRoute<RoamlyRoute.ResetPassword>() == true
        when (sessionState) {
            SessionState.SignedIn ->
                if (!onSignedInScreen) navController.navigateClearingBackStack(RoamlyRoute.Home)
            SessionState.PasswordRecovery ->
                if (!onResetPassword) navController.navigateClearingBackStack(RoamlyRoute.ResetPassword)
            SessionState.SignedOut -> when {
                onSignedInScreen -> navController.navigateClearingBackStack(RoamlyRoute.Welcome)
                // Recovery cancelled or its session lost.
                onResetPassword -> navController.navigateToLogin(passwordChanged = false)
            }
            SessionState.Loading -> Unit
        }
    }

    Box(modifier = modifier) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
        ) {
            composable<RoamlyRoute.Welcome> {
                WelcomeScreen(
                    onLoginClick = { navController.navigate(RoamlyRoute.Login()) },
                    onRegisterClick = { navController.navigate(RoamlyRoute.Register) },
                )
            }
            composable<RoamlyRoute.Login> {
                LoginScreen(
                    onBack = navController::popBackStack,
                    onRegisterClick = {
                        navController.navigate(RoamlyRoute.Register) {
                            popUpTo<RoamlyRoute.Welcome>()
                        }
                    },
                    onForgotPasswordClick = { navController.navigate(RoamlyRoute.ForgotPassword) },
                )
            }
            composable<RoamlyRoute.Register> {
                RegisterScreen(
                    onBack = navController::popBackStack,
                    onLoginClick = {
                        navController.navigate(RoamlyRoute.Login()) {
                            popUpTo<RoamlyRoute.Welcome>()
                        }
                    },
                )
            }
            composable<RoamlyRoute.ForgotPassword> {
                ForgotPasswordScreen(onBack = navController::popBackStack)
            }
            composable<RoamlyRoute.ResetPassword> {
                ResetPasswordScreen(
                    onPasswordChanged = {
                        // Leave before ending the recovery session so the SignedOut handling above
                        // doesn't replace the success message.
                        navController.navigateToLogin(passwordChanged = true)
                        sessionViewModel.signOut()
                    },
                    onCancel = sessionViewModel::signOut,
                )
            }
            composable<RoamlyRoute.Home> {
                HomeScreen(
                    onTabSelected = navController::goToTab,
                    onPlanTrip = { city, country -> navController.navigate(RoamlyRoute.CreateTrip(city, country)) },
                    onOpenAssistant = { navController.goToTab(MainTab.Assistant) },
                    onTripClick = { navController.navigate(RoamlyRoute.TripDetails(it)) },
                )
            }
            composable<RoamlyRoute.Trips> {
                TripsScreen(
                    onTabSelected = navController::goToTab,
                    onCreateTrip = { navController.navigate(RoamlyRoute.CreateTrip()) },
                    onTripClick = { navController.navigate(RoamlyRoute.TripDetails(it)) },
                )
            }
            composable<RoamlyRoute.Assistant> { entry ->
                // Opened from a trip's plan it has a back arrow; as a tab it shows the bottom bar.
                val fromTrip = entry.toRoute<RoamlyRoute.Assistant>().tripId != null
                com.roamly.app.ui.assistant.AssistantScreen(
                    onBack = if (fromTrip) ({ navController.popBackStack() }) else null,
                    onTabSelected = navController::goToTab,
                )
            }
            composable<RoamlyRoute.Settings> {
                com.roamly.app.ui.settings.SettingsScreen(
                    onBack = navController::popBackStack,
                    onEditProfile = { navController.navigate(RoamlyRoute.EditProfile) },
                    onEditInterests = { navController.navigate(RoamlyRoute.Interests) },
                    onLogout = sessionViewModel::signOut,
                )
            }
            composable<RoamlyRoute.CreateTrip> {
                CreateTripScreen(
                    onBack = navController::popBackStack,
                    onSaved = {
                        // TripsViewModel confirms the save when it sees this event.
                        navController.goToTab(MainTab.Trips)
                    },
                )
            }
            composable<RoamlyRoute.TripDetails> {
                TripDetailsScreen(
                    onBack = navController::popBackStack,
                    onEdit = { navController.navigate(RoamlyRoute.EditTrip(it)) },
                    onGeneratePlan = { navController.navigate(RoamlyRoute.AiTripPlan(it)) },
                    onOpenExpenses = { navController.navigate(RoamlyRoute.Expenses(it)) },
                    onOpenBuddies = { navController.navigate(RoamlyRoute.Buddies(it)) },
                    onDeleted = {
                        navController.previousBackStackEntry?.savedStateHandle?.set(TripEvents.KEY, TripEvents.DELETED)
                        navController.popBackStack()
                    },
                )
            }
            composable<RoamlyRoute.AiTripPlan> { entry ->
                val tripId = entry.toRoute<RoamlyRoute.AiTripPlan>().tripId
                AiTripPlanScreen(
                    onBack = navController::popBackStack,
                    onOpenMap = { navController.navigate(RoamlyRoute.TripMap(tripId)) },
                    onOpenAssistant = { navController.navigate(RoamlyRoute.Assistant(tripId)) },
                )
            }
            composable<RoamlyRoute.Buddies> {
                com.roamly.app.ui.buddies.BuddiesScreen(
                    onBack = navController::popBackStack,
                    onOpenChat = { id, name -> navController.navigate(RoamlyRoute.Chat(id, name)) },
                    onOpenConversations = { navController.navigate(RoamlyRoute.Conversations) },
                )
            }
            composable<RoamlyRoute.Conversations> {
                com.roamly.app.ui.chat.ConversationsScreen(
                    onBack = navController::popBackStack,
                    onOpenChat = { id, name -> navController.navigate(RoamlyRoute.Chat(id, name)) },
                )
            }
            composable<RoamlyRoute.Chat> {
                com.roamly.app.ui.chat.ChatScreen(onBack = navController::popBackStack)
            }
            composable<RoamlyRoute.Expenses> {
                com.roamly.app.ui.expenses.ExpensesScreen(onBack = navController::popBackStack)
            }
            composable<RoamlyRoute.EventsList> {
                EventsScreen(onBack = navController::popBackStack)
            }
            composable<RoamlyRoute.TripMap> {
                TripMapScreen(onBack = navController::popBackStack)
            }
            composable<RoamlyRoute.EditTrip> {
                EditTripScreen(
                    onBack = navController::popBackStack,
                    onSaved = {
                        navController.previousBackStackEntry?.savedStateHandle?.set(TripEvents.KEY, TripEvents.UPDATED)
                        navController.popBackStack()
                    },
                )
            }
            composable<RoamlyRoute.Profile> {
                ProfileScreen(
                    onTabSelected = navController::goToTab,
                    onOpenSettings = { navController.navigate(RoamlyRoute.Settings) },
                    onEditProfile = { navController.navigate(RoamlyRoute.EditProfile) },
                    onEditInterests = { navController.navigate(RoamlyRoute.Interests) },
                )
            }
            composable<RoamlyRoute.Interests> {
                InterestsScreen(
                    onBack = navController::popBackStack,
                    onSaved = {
                        // ProfileViewModel reloads and confirms the save when it sees this flag.
                        navController.previousBackStackEntry?.savedStateHandle
                            ?.set(ProfileViewModel.KEY_INTERESTS_SAVED, true)
                        navController.popBackStack()
                    },
                )
            }
            composable<RoamlyRoute.EditProfile> {
                EditProfileScreen(
                    onBack = navController::popBackStack,
                    onSaved = {
                        // ProfileViewModel reloads and confirms the save when it sees this flag.
                        navController.previousBackStackEntry?.savedStateHandle
                            ?.set(ProfileViewModel.KEY_PROFILE_SAVED, true)
                        navController.popBackStack()
                    },
                )
            }
        }

        // Tapping a message notification opens that chat (once the user is signed in).
        val pendingChat by com.roamly.app.push.PushNavigation.pendingChat.collectAsStateWithLifecycle()
        LaunchedEffect(pendingChat, sessionState) {
            val chat = pendingChat ?: return@LaunchedEffect
            if (sessionState == SessionState.SignedIn) {
                navController.navigate(RoamlyRoute.Chat(chat.partnerId, chat.partnerName))
                com.roamly.app.push.PushNavigation.consumed()
            }
        }

        when (val linkState = recoveryLinkState) {
            RecoveryLinkState.Idle -> Unit
            RecoveryLinkState.Verifying -> LoadingOverlay(message = stringResource(R.string.recovery_link_verifying))
            is RecoveryLinkState.Failed -> RecoveryLinkErrorDialog(
                message = stringResource(linkState.message),
                // A new link can only be requested while signed out.
                onRequestNewLink = if (sessionState == SessionState.SignedOut) {
                    {
                        sessionViewModel.dismissRecoveryLinkError()
                        if (navController.currentDestination?.hasRoute<RoamlyRoute.ForgotPassword>() != true) {
                            navController.navigate(RoamlyRoute.ForgotPassword)
                        }
                    }
                } else {
                    null
                },
                onDismiss = sessionViewModel::dismissRecoveryLinkError,
            )
        }
    }
}

/** Switches between the four main tabs; each tab keeps a single entry so Back leaves the app from Discover. */
private fun NavHostController.goToTab(tab: MainTab) {
    val route: RoamlyRoute = when (tab) {
        MainTab.Discover -> RoamlyRoute.Home
        MainTab.Trips -> RoamlyRoute.Trips
        MainTab.Assistant -> RoamlyRoute.Assistant()
        MainTab.Profile -> RoamlyRoute.Profile
    }
    navigate(route) {
        popUpTo<RoamlyRoute.Home> { inclusive = tab == MainTab.Discover }
        launchSingleTop = true
    }
}

private fun NavHostController.navigateClearingBackStack(route: RoamlyRoute) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
}

/** Login with Welcome below it, as if the user had tapped "Log in" on Welcome. */
private fun NavHostController.navigateToLogin(passwordChanged: Boolean) {
    navigateClearingBackStack(RoamlyRoute.Welcome)
    navigate(RoamlyRoute.Login(passwordChanged = passwordChanged))
}

@Composable
private fun LoadingOverlay(modifier: Modifier = Modifier, message: String? = null) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Block touches to the screen underneath.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator()
            message?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
private fun RecoveryLinkErrorDialog(
    message: String,
    onRequestNewLink: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recovery_link_error_title)) },
        text = { Text(message) },
        confirmButton = {
            if (onRequestNewLink != null) {
                TextButton(onClick = onRequestNewLink) { Text(stringResource(R.string.action_request_new_link)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
            }
        },
        dismissButton = if (onRequestNewLink != null) {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
        } else {
            null
        },
    )
}
