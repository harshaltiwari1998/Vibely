package com.vibely.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.vibely.app.data.remote.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navArgument
import com.vibely.app.data.local.TokenManager
import com.vibely.app.data.remote.ApiService
import com.vibely.app.ui.auth.LoginScreen
import com.vibely.app.ui.auth.SignupScreen
import com.vibely.app.ui.viewmodel.AuthState
import com.vibely.app.ui.viewmodel.AuthViewModel

@Composable
fun VibelyNavGraph(navController: NavHostController, authViewModel: AuthViewModel, api: ApiService, tokenManager: TokenManager) {
    val authState by authViewModel.state.collectAsState()

    // Login and Signup are separate destinations, but a successful auth on
    // either one must navigate to "main" — watching this at the graph level
    // (rather than inside just the "auth" route) means it fires no matter
    // which of the two screens the user is currently on.
    LaunchedEffect(authState) {
        if (authState is AuthState.Success && navController.currentDestination?.route != "main") {
            navController.navigate("main") {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    // A saved session opens straight into the app. The access token only lives 15 minutes,
    // so get a fresh one first: MainScreen hands it to the sockets, which cannot refresh.
    var startDestination by remember { mutableStateOf(if (tokenManager.isLoggedIn()) null else "auth") }
    LaunchedEffect(Unit) {
        if (startDestination == null) {
            val result = withContext(Dispatchers.IO) { ApiClient.refreshSession(tokenManager) }
            if (result == ApiClient.RefreshResult.REJECTED) tokenManager.clear()
            startDestination = if (tokenManager.isLoggedIn()) "main" else "auth"
        }
    }
    val start = startDestination
    if (start == null) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF4A0026)), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    NavHost(navController = navController, startDestination = start) {
        composable("auth") {
            LoginScreen(
                viewModel = authViewModel,
                onNavigateToSignup = { navController.navigate("signup") }
            )
        }
        composable("signup") {
            SignupScreen(
                viewModel = authViewModel,
                onNavigateToLogin = { navController.popBackStack() }
            )
        }
        composable("main") {
            MainScreen(
                api = api,
                token = tokenManager.getAccessToken(),
                userId = tokenManager.getUserId(),
                onLogout = {
                    authViewModel.logout()
                    navController.navigate("auth") {
                        popUpTo("main") { inclusive = true }
                    }
                }
            )
        }
    }
}
