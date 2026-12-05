package kr.ac.cau.hamstermind.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.auth.LoginRoute as LoginScreenRoute
import kr.ac.cau.hamstermind.auth.RegisterRoute as RegisterScreenRoute
import kr.ac.cau.hamstermind.auth.SessionState
import kr.ac.cau.hamstermind.booster.BoosterRoute
import androidx.navigation.toRoute
import kr.ac.cau.hamstermind.inventory.HamsterDetailRoute as HamsterDetailScreenRoute
import kr.ac.cau.hamstermind.inventory.InventoryRoute as InventoryScreenRoute
import kr.ac.cau.hamstermind.profile.AboutRoute as AboutScreenRoute
import kr.ac.cau.hamstermind.profile.ProfileRoute as ProfileScreenRoute
import kr.ac.cau.hamstermind.profile.PublicProfileRoute as PublicProfileScreenRoute
import kr.ac.cau.hamstermind.profile.ShowcaseEditorRoute as ShowcaseEditorScreenRoute
import kr.ac.cau.hamstermind.settings.SettingsRoute as SettingsScreenRoute

/**
 * The navigation graph, driven by the [SessionState].
 *
 * Screens never navigate between "logged in" and "logged out" themselves: they
 * report to the session ([onSignedIn], [onLogout]) and the session state moves
 * the graph. So a logout, a 401 in the middle of C's inventory and an invalid
 * token at startup all reach Login through the same code.
 */
@Composable
fun HamstermindNavHost(
    session: SessionState,
    onSignedIn: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Nothing is decided while the token is being checked: no NavHost yet, so
    // no destination can flash before the answer is known.
    if (session == SessionState.Loading) {
        LoadingScreen(modifier)
        return
    }

    val nav = rememberNavController()
    // The start destination is fixed once, from the first decided state;
    // later changes navigate instead (below). A NavHost whose start
    // destination changes would rebuild its graph and lose the back stack.
    val start: Any = remember { if (session == SessionState.Authenticated) HomeRoute else LoginRoute }

    LaunchedEffect(session) {
        val onAuthScreen = nav.currentDestination?.let { dest ->
            dest.hasRoute<LoginRoute>() || dest.hasRoute<RegisterRoute>()
        } ?: false
        when (session) {
            SessionState.Authenticated -> if (onAuthScreen) nav.resetTo(HomeRoute)
            is SessionState.Unauthenticated -> if (!onAuthScreen) nav.resetTo(LoginRoute)
            SessionState.Loading -> Unit
        }
    }

    NavHost(navController = nav, startDestination = start, modifier = modifier) {
        composable<LoginRoute> {
            LoginScreenRoute(
                onLoggedIn = onSignedIn,
                // Swap rather than push: twenty Login <-> Register round trips
                // must not leave twenty screens for the back button to walk.
                onGoToRegister = {
                    nav.navigate(RegisterRoute) { popUpTo<LoginRoute> { inclusive = true } }
                },
            )
        }
        composable<RegisterRoute> {
            RegisterScreenRoute(
                onRegistered = onSignedIn,
                onGoToLogin = {
                    nav.navigate(LoginRoute) { popUpTo<RegisterRoute> { inclusive = true } }
                },
            )
        }
        composable<HomeRoute> {
            BoosterRoute(
                onLogout = onLogout,
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                onOpenInventory = { nav.navigate(InventoryRoute) { launchSingleTop = true } },
                onOpenProfile = { nav.navigate(ProfileRoute) { launchSingleTop = true } },
            )
        }
        composable<InventoryRoute> {
            InventoryScreenRoute(
                // Guarded like Settings is: a double tap on Back would pop
                // Home too and leave an empty screen.
                onBack = { if (nav.currentDestination?.hasRoute<InventoryRoute>() == true) nav.popBackStack() },
                // The empty collection offers a booster. Popping rather than
                // navigating: Home is already underneath, and pushing a second
                // copy of it would put the inventory back on the back button.
                onGoToBooster = { if (nav.currentDestination?.hasRoute<InventoryRoute>() == true) nav.popBackStack() },
                onOpenCard = { id -> nav.navigate(HamsterDetailRoute(id)) { launchSingleTop = true } },
            )
        }
        composable<ProfileRoute> {
            ProfileScreenRoute(
                onBack = { if (nav.currentDestination?.hasRoute<ProfileRoute>() == true) nav.popBackStack() },
                onEditShowcase = { nav.navigate(ShowcaseEditorRoute) { launchSingleTop = true } },
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                onOpenCard = { id -> nav.navigate(HamsterDetailRoute(id)) { launchSingleTop = true } },
                onViewPlayer = { nav.navigate(PublicProfileRoute) { launchSingleTop = true } },
                onOpenAbout = { nav.navigate(AboutRoute) { launchSingleTop = true } },
            )
        }
        composable<AboutRoute> {
            AboutScreenRoute(
                onBack = { if (nav.currentDestination?.hasRoute<AboutRoute>() == true) nav.popBackStack() },
            )
        }
        composable<PublicProfileRoute> {
            PublicProfileScreenRoute(
                onBack = {
                    if (nav.currentDestination?.hasRoute<PublicProfileRoute>() == true) nav.popBackStack()
                },
                onOpenCard = { id -> nav.navigate(HamsterDetailRoute(id)) { launchSingleTop = true } },
            )
        }
        composable<ShowcaseEditorRoute> {
            ShowcaseEditorScreenRoute(
                onBack = {
                    if (nav.currentDestination?.hasRoute<ShowcaseEditorRoute>() == true) nav.popBackStack()
                },
            )
        }

        composable<HamsterDetailRoute> { entry ->
            HamsterDetailScreenRoute(
                hamsterId = entry.toRoute<HamsterDetailRoute>().hamsterId,
                onBack = { if (nav.currentDestination?.hasRoute<HamsterDetailRoute>() == true) nav.popBackStack() },
            )
        }
        composable<SettingsRoute> {
            SettingsScreenRoute(
                // Guarded: a double tap on Back would otherwise pop Home too
                // and leave an empty screen.
                onBack = { if (nav.currentDestination?.hasRoute<SettingsRoute>() == true) nav.popBackStack() },
                // A deleted account ends the session like a logout does: the
                // token is already wiped, the state change resets the back
                // stack to Login, and nothing is left to call GET /me with it.
                onAccountDeleted = onLogout,
            )
        }
    }
}

/**
 * Replaces the whole back stack with [route]: after a logout, back must not
 * return to a logged-in screen, and after a login it must not return to Login.
 */
private fun NavHostController.resetTo(route: Any) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
private fun LoadingScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The app name, so the transition from the launch splash is not a
        // blank frame.
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        CircularProgressIndicator()
    }
}
