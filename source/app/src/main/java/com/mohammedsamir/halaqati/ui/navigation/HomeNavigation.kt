package com.mohammedsamir.halaqati.ui.navigation

import androidx.navigation.NavController

/** Return to the existing home entry instead of creating a duplicate tab root. */
internal fun NavController.returnToHome() {
    if (currentDestination?.route == AppDestination.Home.route) return
    if (!popBackStack(AppDestination.Home.route, inclusive = false)) {
        navigate(AppDestination.Home.route) {
            launchSingleTop = true
            popUpTo(graph.id)
        }
    }
}
