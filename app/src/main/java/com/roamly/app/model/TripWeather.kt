package com.roamly.app.model

import java.time.LocalDate

/** One day of weather. [rainChance] (percent) only exists in forecasts, [rainMm] only in past data. */
data class WeatherDay(
    val date: LocalDate,
    /** WMO weather code, see [weatherCodeKind]. */
    val code: Int,
    val tempMax: Double,
    val tempMin: Double,
    val rainChance: Int?,
    val rainMm: Double?,
)

/** Where the numbers come from, so the UI can say how far to trust them. */
enum class WeatherSource {
    /** A real forecast (only available for about the next 16 days). */
    Forecast,

    /** The trip is further away: the same dates one year ago, as a rough idea. */
    LastYear,

    /** The trip is in the past: what the weather actually was. */
    Past,
}

data class TripWeather(val days: List<WeatherDay>, val source: WeatherSource)

enum class WeatherError {
    CityNotFound,
    Network,
    Unknown,
}

class WeatherException(val error: WeatherError, cause: Throwable? = null) : Exception(error.name, cause)

enum class WeatherKind { Clear, PartlyCloudy, Cloudy, Fog, Drizzle, Rain, Snow, Showers, Thunderstorm }

/** Groups the WMO codes Open-Meteo returns into a few kinds the UI can name and draw. */
fun weatherCodeKind(code: Int): WeatherKind = when (code) {
    0, 1 -> WeatherKind.Clear
    2 -> WeatherKind.PartlyCloudy
    3 -> WeatherKind.Cloudy
    45, 48 -> WeatherKind.Fog
    51, 53, 55, 56, 57 -> WeatherKind.Drizzle
    61, 63, 65, 66, 67 -> WeatherKind.Rain
    71, 73, 75, 77, 85, 86 -> WeatherKind.Snow
    80, 81, 82 -> WeatherKind.Showers
    95, 96, 99 -> WeatherKind.Thunderstorm
    else -> WeatherKind.Cloudy
}
