package com.thurble.editor.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.thurble.editor.ui.editor.EditorScreen
import com.thurble.editor.ui.home.HomeScreen
import com.thurble.editor.ui.splash.SplashScreen

@Composable
fun ThurbleNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "splash") {
        composable("splash") {
            SplashScreen(
                onOpenEditor = { id ->
                    nav.navigate("home") { popUpTo("splash") { inclusive = true } }
                    nav.navigate("editor/$id")
                },
                onOpenHome = { nav.navigate("home") { popUpTo("splash") { inclusive = true } } }
            )
        }
        composable("home") {
            HomeScreen(onOpenEditor = { id -> nav.navigate("editor/$id") })
        }
        composable(
            route = "editor/{projectId}",
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) {
            EditorScreen(onBack = { nav.popBackStack() })
        }
    }
}
