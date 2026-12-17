package com.roamly.app.data.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TIMEOUT_MS = 12_000

/** A tiny GET-and-parse helper for the public, key-less APIs (Open-Meteo, Wikipedia). */
internal fun getJson(url: String): JsonElement {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/json")
        // Wikimedia asks every client to identify itself.
        connection.setRequestProperty("User-Agent", "Roamly-App/1.0 (Android)")
        val code = connection.responseCode
        if (code !in 200..299) throw IOException("HTTP $code")
        return Json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() })
    } finally {
        connection.disconnect()
    }
}

/** POSTs a form field and parses the JSON answer; used for the OpenStreetMap (Overpass) queries. */
internal fun postFormJson(url: String, field: String, value: String, timeoutMs: Int): JsonElement {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        connection.setRequestProperty("User-Agent", "Roamly-App/1.0 (Android)")
        connection.outputStream.use { it.write("$field=${java.net.URLEncoder.encode(value, "UTF-8")}".toByteArray()) }
        val code = connection.responseCode
        if (code !in 200..299) throw IOException("HTTP $code")
        return Json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() })
    } finally {
        connection.disconnect()
    }
}
