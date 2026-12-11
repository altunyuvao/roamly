package com.roamly.app.util

import androidx.annotation.StringRes
import com.roamly.app.R
import java.time.LocalTime

@StringRes
fun greetingFor(time: LocalTime = LocalTime.now()): Int = when (time.hour) {
    in 5..11 -> R.string.greeting_morning
    in 12..17 -> R.string.greeting_afternoon
    else -> R.string.greeting_evening
}
