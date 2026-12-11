package com.roamly.app.ui.trips

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.roamly.app.R
import com.roamly.app.model.WeatherDay
import com.roamly.app.model.WeatherKind
import com.roamly.app.model.WeatherSource
import com.roamly.app.model.weatherCodeKind
import com.roamly.app.util.AppLocale
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val DayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, EEE", AppLocale)

/** The weather section of the trip details screen. */
@Composable
internal fun WeatherCard(state: WeatherUiState, onRetry: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.weather_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            when (state) {
                WeatherUiState.Loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                is WeatherUiState.Failed -> {
                    Text(stringResource(state.message), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                }
                is WeatherUiState.Loaded -> {
                    state.weather.days.forEach { WeatherRow(it) }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(state.weather.source.noteRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherRow(day: WeatherDay) {
    val kind = weatherCodeKind(day.code)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(kind.emoji(), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(day.date.format(DayFormatter), style = MaterialTheme.typography.bodyLarge)
            val rain = when {
                day.rainChance != null && day.rainChance > 0 -> stringResource(R.string.weather_rain_chance, day.rainChance)
                day.rainMm != null && day.rainMm >= 0.5 ->
                    stringResource(R.string.weather_rain_mm, "%.1f".format(AppLocale, day.rainMm))
                else -> null
            }
            Text(
                listOfNotNull(stringResource(kind.labelRes()), rain).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(R.string.weather_temp_range, day.tempMax.roundToInt(), day.tempMin.roundToInt()),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@StringRes
private fun WeatherSource.noteRes(): Int = when (this) {
    WeatherSource.Forecast -> R.string.weather_source_forecast
    WeatherSource.LastYear -> R.string.weather_source_last_year
    WeatherSource.Past -> R.string.weather_source_past
}

private fun WeatherKind.emoji(): String = when (this) {
    WeatherKind.Clear -> "☀️"
    WeatherKind.PartlyCloudy -> "⛅"
    WeatherKind.Cloudy -> "☁️"
    WeatherKind.Fog -> "🌫️"
    WeatherKind.Drizzle -> "🌦️"
    WeatherKind.Rain -> "🌧️"
    WeatherKind.Snow -> "❄️"
    WeatherKind.Showers -> "🌧️"
    WeatherKind.Thunderstorm -> "⛈️"
}

@StringRes
private fun WeatherKind.labelRes(): Int = when (this) {
    WeatherKind.Clear -> R.string.weather_clear
    WeatherKind.PartlyCloudy -> R.string.weather_partly_cloudy
    WeatherKind.Cloudy -> R.string.weather_cloudy
    WeatherKind.Fog -> R.string.weather_fog
    WeatherKind.Drizzle -> R.string.weather_drizzle
    WeatherKind.Rain -> R.string.weather_rain
    WeatherKind.Snow -> R.string.weather_snow
    WeatherKind.Showers -> R.string.weather_showers
    WeatherKind.Thunderstorm -> R.string.weather_thunderstorm
}
