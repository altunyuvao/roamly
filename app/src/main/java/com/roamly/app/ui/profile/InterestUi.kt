package com.roamly.app.ui.profile

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nightlife
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.ui.graphics.vector.ImageVector
import com.roamly.app.R
import com.roamly.app.model.Interest

/** Turkish display label. The stored key stays English. */
@StringRes
internal fun Interest.labelRes(): Int = when (this) {
    Interest.Concerts -> R.string.interest_concerts
    Interest.Festivals -> R.string.interest_festivals
    Interest.History -> R.string.interest_history
    Interest.Food -> R.string.interest_food
    Interest.Nature -> R.string.interest_nature
    Interest.Beach -> R.string.interest_beach
    Interest.Art -> R.string.interest_art
    Interest.Nightlife -> R.string.interest_nightlife
    Interest.Photography -> R.string.interest_photography
    Interest.Adventure -> R.string.interest_adventure
}

internal fun Interest.icon(): ImageVector = when (this) {
    Interest.Concerts -> Icons.Filled.MusicNote
    Interest.Festivals -> Icons.Filled.Celebration
    Interest.History -> Icons.Filled.AccountBalance
    Interest.Food -> Icons.Filled.Restaurant
    Interest.Nature -> Icons.Filled.Park
    Interest.Beach -> Icons.Filled.BeachAccess
    Interest.Art -> Icons.Filled.Palette
    Interest.Nightlife -> Icons.Filled.Nightlife
    Interest.Photography -> Icons.Filled.PhotoCamera
    Interest.Adventure -> Icons.Filled.Hiking
}
