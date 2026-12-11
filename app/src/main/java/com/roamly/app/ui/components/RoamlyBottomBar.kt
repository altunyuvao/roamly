package com.roamly.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.roamly.app.R

/** The four main areas of the app, shown in the bottom bar. */
enum class MainTab(@param:StringRes val label: Int, val icon: ImageVector) {
    Discover(R.string.tab_discover, Icons.Filled.Explore),
    Trips(R.string.tab_trips, Icons.Filled.Flight),
    Assistant(R.string.tab_assistant, Icons.Filled.AutoAwesome),
    Profile(R.string.tab_profile, Icons.Filled.Person),
}

@Composable
fun RoamlyBottomBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    NavigationBar {
        MainTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { if (tab != selected) onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}
