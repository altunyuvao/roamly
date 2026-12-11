package com.roamly.app.domain.repository

import com.roamly.app.model.TripWeather
import java.time.LocalDate

interface WeatherRepository {
    /** Weather for a trip's city and dates; see [com.roamly.app.model.WeatherSource] for what is shown when. */
    suspend fun loadWeather(
        city: String,
        country: String,
        start: LocalDate,
        end: LocalDate,
    ): Result<TripWeather>
}
