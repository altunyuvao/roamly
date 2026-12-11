package com.roamly.app.ui.map

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamly.app.R
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.Locale

// OpenFreeMap serves OpenStreetMap-based vector tiles for free, without an API key.
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val SOURCE_ID = "places-source"
private const val CIRCLE_LAYER_ID = "places-circles"
private const val LABEL_LAYER_ID = "places-labels"
private const val TAP_RADIUS_PX = 36f

/** Colour per category name sent by the Places agent. */
private val CategoryColors = linkedMapOf(
    "gezilecek yer" to 0xFFE64A19.toInt(),
    "müze" to 0xFF6A1B9A.toInt(),
    "park" to 0xFF2E7D32.toInt(),
    "yemek" to 0xFFF9A825.toInt(),
)
private const val DefaultPlaceColor = 0xFF1565C0.toInt()

/** "Harita": the real places found for the trip's city, on an OpenStreetMap-based map. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripMapScreen(
    onBack: () -> Unit,
    viewModel: TripMapViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.map_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val data = uiState.data
            when {
                uiState.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                data == null || (data.center == null && data.places.isEmpty()) -> Text(
                    stringResource(R.string.map_no_data),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
                else -> {
                    PlacesMap(
                        data = data,
                        onSelect = viewModel::onSelect,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (uiState.isLocating) {
                        InfoCard(stringResource(R.string.map_locating), Modifier.align(Alignment.TopCenter))
                    } else if (data.places.isEmpty()) {
                        InfoCard(stringResource(R.string.map_no_places), Modifier.align(Alignment.TopCenter))
                    }
                    val selected = uiState.selected
                    if (selected != null) {
                        SelectedPlaceCard(selected, Modifier.align(Alignment.BottomCenter))
                    } else if (data.places.isNotEmpty()) {
                        Legend(Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlacesMap(data: MapData, onSelect: (MapPlace?) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context)
    }

    // MapView needs the host's lifecycle forwarded to it.
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> mapView.onCreate(null)
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // Leaving the screen while the activity lives on: walk the MapView down ourselves.
            val state = lifecycle.currentState
            if (state != Lifecycle.State.DESTROYED) {
                if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
                if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
                mapView.onDestroy()
            }
        }
    }

    val latest = androidx.compose.runtime.rememberUpdatedState(data)
    // The style and layers are built once; later place changes only update the data of the source.
    LaunchedEffect(mapView) {
        mapView.getMapAsync { map -> setUpMap(map, { latest.value }, onSelect) }
    }
    LaunchedEffect(mapView, data.places) {
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                (style.getSource(SOURCE_ID) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(data.places.map(::placeFeature)))
                fitCamera(map, data)
            }
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun placeFeature(place: MapPlace): Feature =
    Feature.fromGeometry(Point.fromLngLat(place.lon, place.lat)).apply {
        addStringProperty("name", place.name)
        addStringProperty("category", place.category)
        addStringProperty("label", place.day?.let { "$it. ${place.name}" } ?: place.name)
    }

private fun fitCamera(map: MapLibreMap, data: MapData) {
    val points = data.places.map { LatLng(it.lat, it.lon) } +
        listOfNotNull(data.center?.let { LatLng(it.lat, it.lon) })
    when {
        points.size >= 2 -> map.moveCamera(
            CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(points).build(), 100),
        )
        points.size == 1 -> map.moveCamera(CameraUpdateFactory.newLatLngZoom(points.first(), 13.0))
    }
}

private fun setUpMap(map: MapLibreMap, dataProvider: () -> MapData, onSelect: (MapPlace?) -> Unit) {
    map.setStyle(STYLE_URL) { style ->
        val data = dataProvider()
        val features = data.places.map(::placeFeature)
        style.addSource(GeoJsonSource(SOURCE_ID, FeatureCollection.fromFeatures(features)))

        val colorStops = CategoryColors.map { (category, color) -> Expression.stop(category, Expression.color(color)) }
        style.addLayer(
            CircleLayer(CIRCLE_LAYER_ID, SOURCE_ID).withProperties(
                PropertyFactory.circleRadius(10f),
                PropertyFactory.circleColor(
                    Expression.match(
                        Expression.get("category"),
                        Expression.color(DefaultPlaceColor),
                        *colorStops.toTypedArray(),
                    ),
                ),
                PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
                PropertyFactory.circleStrokeWidth(2f),
            ),
        )
        style.addLayer(
            SymbolLayer(LABEL_LAYER_ID, SOURCE_ID).withProperties(
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(13f),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textOffset(arrayOf(0f, 1.2f)),
                PropertyFactory.textOptional(true),
                PropertyFactory.textAllowOverlap(false),
                PropertyFactory.textColor(android.graphics.Color.DKGRAY),
                PropertyFactory.textHaloColor(android.graphics.Color.WHITE),
                PropertyFactory.textHaloWidth(1.5f),
            ),
        )

        fitCamera(map, data)
    }

    map.addOnMapClickListener { latLng ->
        val screen = map.projection.toScreenLocation(latLng)
        val area = RectF(
            screen.x - TAP_RADIUS_PX,
            screen.y - TAP_RADIUS_PX,
            screen.x + TAP_RADIUS_PX,
            screen.y + TAP_RADIUS_PX,
        )
        val name = map.queryRenderedFeatures(area, CIRCLE_LAYER_ID).firstOrNull()?.getStringProperty("name")
        val place = dataProvider().places.firstOrNull { it.name == name }
        onSelect(place)
        place != null
    }
}

@Composable
private fun SelectedPlaceCard(place: MapPlace, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CategoryDot(place.category)
            Column {
                Text(place.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(
                        place.day?.let { stringResource(R.string.ai_plan_day, it) },
                        place.category.titleCaseTr(),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Legend(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryColors.keys.forEach { category ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryDot(category)
                    Text(category.titleCaseTr(), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun InfoCard(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun CategoryDot(category: String) {
    Box(
        Modifier
            .size(14.dp)
            .background(Color(CategoryColors[category] ?: DefaultPlaceColor), CircleShape),
    )
}

private fun String.titleCaseTr(): String =
    replaceFirstChar { it.titlecase(Locale.forLanguageTag("tr")) }
