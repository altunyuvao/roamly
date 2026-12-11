package com.roamly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import coil3.compose.AsyncImage
import com.roamly.app.domain.repository.PlaceSearchRepository
import com.roamly.app.ui.theme.RoamlyDeepGradient
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class CityPhotoViewModel @Inject constructor(private val placeSearch: PlaceSearchRepository) : ViewModel() {
    suspend fun photoFor(city: String, country: String): String? =
        placeSearch.cityPhotoUrl(city) ?: placeSearch.cityPhotoUrl("$city, $country")
}

/**
 * A city picture (from Wikipedia) behind [content], with a brand gradient while it loads or when there is
 * no picture, and a dark scrim at the bottom so white text stays readable.
 */
@Composable
fun CityPhoto(
    city: String,
    country: String,
    modifier: Modifier = Modifier,
    viewModel: CityPhotoViewModel = hiltViewModel(),
    content: @Composable BoxScope.() -> Unit = {},
) {
    val url by produceState<String?>(null, city, country) { value = viewModel.photoFor(city, country) }
    Box(modifier) {
        Box(Modifier.fillMaxSize().background(RoamlyDeepGradient))
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xCC000000)))),
        )
        content()
    }
}
