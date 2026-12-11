package com.roamly.app.data.repository

import com.roamly.app.domain.repository.WeatherRepository
import com.roamly.app.model.TripWeather
import com.roamly.app.model.WeatherDay
import com.roamly.app.model.WeatherError
import com.roamly.app.model.WeatherException
import com.roamly.app.model.WeatherSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val FORECAST_DAYS = 15L
private const val MAX_SHOWN_DAYS = 14L
private const val TIMEOUT_MS = 15_000

/**
 * Weather from Open-Meteo (free, no key): the city is geocoded first, then
 *  - a real forecast when the trip starts within the next ~2 weeks,
 *  - the same dates one year ago when it is further away,
 *  - what actually happened when the trip is over.
 */
class WeatherRepositoryImpl @Inject constructor() : WeatherRepository {

    override suspend fun loadWeather(
        city: String,
        country: String,
        start: LocalDate,
        end: LocalDate,
    ): Result<TripWeather> = try {
        Result.success(withContext(Dispatchers.IO) { load(city, country, start, end) })
    } catch (e: CancellationException) {
        throw e
    } catch (e: WeatherException) {
        Result.failure(e)
    } catch (e: IOException) {
        Result.failure(WeatherException(WeatherError.Network, e))
    } catch (e: Exception) {
        Result.failure(WeatherException(WeatherError.Unknown, e))
    }

    private fun load(city: String, country: String, start: LocalDate, end: LocalDate): TripWeather {
        val (lat, lon) = geocode(city, country)
        val today = LocalDate.now()
        val lastForecastDay = today.plusDays(FORECAST_DAYS)
        val shownEnd = minOf(end, start.plusDays(MAX_SHOWN_DAYS - 1))

        return when {
            end < today -> TripWeather(archive(lat, lon, start, shownEnd, shiftYears = 0), WeatherSource.Past)
            start <= lastForecastDay -> {
                val from = maxOf(start, today)
                val to = minOf(shownEnd, lastForecastDay)
                TripWeather(forecast(lat, lon, from, to), WeatherSource.Forecast)
            }
            else -> TripWeather(archive(lat, lon, start, shownEnd, shiftYears = 1), WeatherSource.LastYear)
        }
    }

    private fun geocode(city: String, country: String): Pair<Double, Double> {
        val name = URLEncoder.encode(city, "UTF-8")
        val body = get("https://geocoding-api.open-meteo.com/v1/search?count=5&language=tr&format=json&name=$name")
        val results = body.jsonObject["results"]?.jsonArray.orEmpty()
        val best = results.firstOrNull { it.jsonObject.str("country").equals(country, ignoreCase = true) }
            ?: results.firstOrNull()
            ?: throw WeatherException(WeatherError.CityNotFound)
        val obj = best.jsonObject
        val lat = obj["latitude"]?.jsonPrimitive?.doubleOrNull
        val lon = obj["longitude"]?.jsonPrimitive?.doubleOrNull
        if (lat == null || lon == null) throw WeatherException(WeatherError.CityNotFound)
        return lat to lon
    }

    private fun forecast(lat: Double, lon: Double, from: LocalDate, to: LocalDate): List<WeatherDay> {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&start_date=$from&end_date=$to"
        return parseDaily(get(url), probabilityKey = "precipitation_probability_max", sumKey = null, shiftYears = 0)
    }

    private fun archive(lat: Double, lon: Double, from: LocalDate, to: LocalDate, shiftYears: Long): List<WeatherDay> {
        val url = "https://archive-api.open-meteo.com/v1/archive?latitude=$lat&longitude=$lon" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum" +
            "&timezone=auto&start_date=${from.minusYears(shiftYears)}&end_date=${to.minusYears(shiftYears)}"
        return parseDaily(get(url), probabilityKey = null, sumKey = "precipitation_sum", shiftYears = shiftYears)
    }

    private fun parseDaily(body: JsonElement, probabilityKey: String?, sumKey: String?, shiftYears: Long): List<WeatherDay> {
        val daily = body.jsonObject["daily"]?.jsonObject ?: return emptyList()
        val times = daily["time"]?.jsonArray ?: return emptyList()
        val codes = daily["weather_code"]?.jsonArray
        val max = daily["temperature_2m_max"]?.jsonArray
        val min = daily["temperature_2m_min"]?.jsonArray
        val chance = probabilityKey?.let { daily[it]?.jsonArray }
        val sums = sumKey?.let { daily[it]?.jsonArray }
        return times.indices.mapNotNull { i ->
            val date = runCatching { LocalDate.parse(times[i].jsonPrimitive.content) }.getOrNull() ?: return@mapNotNull null
            val hi = max.num(i) ?: return@mapNotNull null
            val lo = min.num(i) ?: return@mapNotNull null
            WeatherDay(
                date = date.plusYears(shiftYears),
                code = codes?.getOrNull(i)?.jsonPrimitive?.intOrNull ?: 3,
                tempMax = hi,
                tempMin = lo,
                rainChance = chance?.getOrNull(i)?.jsonPrimitive?.intOrNull,
                rainMm = sums.num(i),
            )
        }
    }

    private fun get(url: String): JsonElement {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Open-Meteo HTTP $code")
            return Json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonArray?.num(index: Int): Double? = this?.getOrNull(index)?.jsonPrimitive?.doubleOrNull
}
