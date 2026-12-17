package com.roamly.app.ui.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.roamly.app.R
import com.roamly.app.model.BudgetPreference
import com.roamly.app.model.ProfileError
import com.roamly.app.model.ProfileException
import com.roamly.app.model.TravelStyle
import com.roamly.app.util.AppLocale

/** Profile photo, or initials / a person icon when there is none. */
@Composable
internal fun ProfileAvatar(fullName: String?, modifier: Modifier = Modifier, size: Dp = 96.dp, avatarUrl: String? = null) {
    val initials = fullName.orEmpty()
        .split(' ')
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().toString().uppercase(AppLocale) }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (avatarUrl != null) {
                coil3.compose.AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(size),
                )
            } else if (initials.isEmpty()) {
                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(size / 2))
            } else {
                Text(initials, style = MaterialTheme.typography.headlineMedium)
            }
        }
    }
}

/** Read-only dropdown with a "Not set" option that selects null. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> ProfileDropdown(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: @Composable (T) -> String,
    onSelected: (T?) -> Unit,
    enabled: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = it },
    ) {
        OutlinedTextField(
            value = selected?.let { optionLabel(it) } ?: stringResource(R.string.profile_not_set),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile_not_set)) },
                onClick = {
                    onSelected(null)
                    expanded = false
                },
                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
            )
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@StringRes
internal fun TravelStyle.labelRes(): Int = when (this) {
    TravelStyle.Adventure -> R.string.travel_style_adventure
    TravelStyle.Relaxation -> R.string.travel_style_relaxation
    TravelStyle.Culture -> R.string.travel_style_culture
    TravelStyle.Food -> R.string.travel_style_food
    TravelStyle.Nature -> R.string.travel_style_nature
    TravelStyle.CityBreak -> R.string.travel_style_city_break
    TravelStyle.Backpacking -> R.string.travel_style_backpacking
    TravelStyle.Luxury -> R.string.travel_style_luxury
}

@StringRes
internal fun BudgetPreference.labelRes(): Int = when (this) {
    BudgetPreference.Budget -> R.string.budget_budget
    BudgetPreference.MidRange -> R.string.budget_mid_range
    BudgetPreference.Luxury -> R.string.budget_luxury
}

/** A user-facing message for a failed profile request; never the raw backend error. */
@StringRes
internal fun Throwable.profileMessageRes(): Int = when ((this as? ProfileException)?.error) {
    ProfileError.UsernameTaken -> R.string.error_username_taken
    ProfileError.NotSignedIn -> R.string.error_profile_signed_out
    ProfileError.Network -> R.string.error_network
    ProfileError.Unknown, null -> R.string.error_unknown
}
