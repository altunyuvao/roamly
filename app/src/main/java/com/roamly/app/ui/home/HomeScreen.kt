package com.roamly.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.roamly.app.R
import com.roamly.app.model.Destination
import com.roamly.app.model.cityName
import com.roamly.app.model.countryName
import com.roamly.app.model.highlightText
import com.roamly.app.util.AppLanguage
import com.roamly.app.util.currentLanguage
import com.roamly.app.model.PlaceSuggestion
import com.roamly.app.ui.components.MainTab
import com.roamly.app.ui.components.RoamlyBottomBar
import com.roamly.app.ui.profile.icon
import com.roamly.app.ui.profile.labelRes
import com.roamly.app.ui.theme.RoamlyGradient
import com.roamly.app.ui.theme.RoamlyTheme

/** "Keşfet": search for any city and see destinations ranked by the user's interests. */
@Composable
fun HomeScreen(
    onTabSelected: (MainTab) -> Unit,
    /** Start a new trip to this place (from the search box or a recommendation). */
    onPlanTrip: (city: String, country: String) -> Unit,
    onOpenAssistant: () -> Unit,
    onTripClick: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeContent(
        uiState = uiState,
        onTabSelected = onTabSelected,
        onQueryChange = viewModel::onQueryChange,
        onClearSearch = viewModel::clearSearch,
        onPlanTrip = onPlanTrip,
        onOpenAssistant = onOpenAssistant,
        onTripClick = onTripClick,
        onFilter = viewModel::onFilter,
        onCountry = viewModel::onCountry,
    )
}

@Composable
private fun HomeContent(
    uiState: HomeUiState,
    onTabSelected: (MainTab) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onPlanTrip: (String, String) -> Unit,
    onOpenAssistant: () -> Unit,
    onTripClick: (String) -> Unit,
    onFilter: (com.roamly.app.model.Interest?) -> Unit,
    onCountry: (String?) -> Unit,
) {
    val searching = uiState.query.trim().length >= 2
    Scaffold(
        bottomBar = { RoamlyBottomBar(MainTab.Discover, onTabSelected) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Header(uiState = uiState, onQueryChange = onQueryChange, onClearSearch = onClearSearch)
            }
            if (searching) {
                when {
                    uiState.isSearching && uiState.results.isEmpty() -> item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    uiState.noResults -> item {
                        Text(
                            stringResource(R.string.home_search_no_results),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                    else -> items(uiState.results, key = { "${it.city}|${it.country}|${it.region}" }) { place ->
                        SearchResultRow(place, onClick = { onPlanTrip(place.city, place.country) })
                    }
                }
            } else {
                uiState.upcomingTrip?.let { trip ->
                    item { UpcomingTripCard(trip, onClick = { onTripClick(trip.id) }) }
                }
                item { AssistantBanner(onOpenAssistant) }
                if (uiState.countries.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.home_countries),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(uiState.countries, key = { it.nameEn }) { c ->
                                    CountryCardItem(c, selected = uiState.countryFilter == c.nameEn, onClick = { onCountry(c.nameEn) })
                                }
                            }
                        }
                    }
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(com.roamly.app.model.Interest.entries.toList()) { interest ->
                            androidx.compose.material3.FilterChip(
                                selected = uiState.filter == interest,
                                onClick = { onFilter(interest) },
                                leadingIcon = { Icon(interest.icon(), null, modifier = Modifier.size(18.dp)) },
                                label = { Text(stringResource(interest.labelRes())) },
                            )
                        }
                    }
                }
                item {
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(
                                if (uiState.personalised) R.string.home_for_you else R.string.home_popular_destinations,
                            ),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            stringResource(
                                if (uiState.personalised) R.string.home_for_you_hint else R.string.home_popular_hint,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(uiState.recommended, key = { it.destination.id }) { item ->
                            DestinationCard(item, onClick = { onPlanTrip(item.destination.cityName(), item.destination.countryName()) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(uiState: HomeUiState, onQueryChange: (String) -> Unit, onClearSearch: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(RoamlyGradient),
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.home_greeting, stringResource(uiState.greeting)),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
            )
            Text(
                stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(16.dp))
            TextField(
                value = uiState.query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.home_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.query.isNotEmpty()) {
                        IconButton(onClick = onClearSearch) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.home_search_clear))
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SearchResultRow(place: PlaceSuggestion, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        com.roamly.app.ui.components.CityPhoto(
            city = place.city,
            country = place.country,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)),
        ) {
            Icon(Icons.Filled.Place, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.Center).size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(place.city, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(place.region, place.country).joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            stringResource(R.string.home_search_plan),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun UpcomingTripCard(trip: com.roamly.app.model.Trip, onClick: () -> Unit) {
    val today = java.time.LocalDate.now()
    val daysLeft = java.time.temporal.ChronoUnit.DAYS.between(today, trip.startDate)
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        com.roamly.app.ui.components.CityPhoto(
            city = trip.destinationCity,
            country = trip.destinationCountry,
            modifier = Modifier.fillMaxWidth().height(180.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
            ) {
                Text(
                    when {
                        daysLeft > 0 -> stringResource(R.string.home_trip_days_left, daysLeft)
                        else -> stringResource(R.string.home_trip_ongoing)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(stringResource(R.string.home_next_trip), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                Text(trip.destinationCity, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(trip.destinationCountry, style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.9f))
            }
        }
    }
}

@Composable
private fun CountryCardItem(country: CountryCard, selected: Boolean, onClick: () -> Unit) {
    val name = if (currentLanguage == AppLanguage.English) country.nameEn else country.name
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.width(132.dp).height(96.dp),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(RoamlyGradient))
            if (country.photoUrl != null) {
                AsyncImage(model = country.photoUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000)), startY = 40f)),
            )
            Text(
                name,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            )
        }
    }
}

@Composable
private fun AssistantBanner(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.onSecondary, modifier = Modifier.padding(11.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_assistant_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.home_assistant_subtitle), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun DestinationCard(item: RecommendedDestination, onClick: () -> Unit) {
    val d = item.destination
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier
            .width(240.dp)
            .height(300.dp),
    ) {
        Box(Modifier.fillMaxSize()) {
            // Gradient shows while (or if) the photo is not available.
            Box(Modifier.fillMaxSize().background(RoamlyGradient))
            if (item.photoUrl != null) {
                AsyncImage(
                    model = item.photoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Filled.Flight,
                    null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.align(Alignment.Center).size(64.dp),
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)), startY = 300f)),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.matches.isNotEmpty()) {
                    val names = item.matches.take(2).map { stringResource(it.labelRes()) }
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondary) {
                        Text(
                            stringResource(R.string.home_match, names.joinToString(", ")),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(d.cityName(), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(d.countryName(), style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.85f))
                Text(
                    d.highlightText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeContentPreview() {
    RoamlyTheme {
        HomeContent(
            uiState = HomeUiState(
                greeting = R.string.greeting_morning,
                recommended = listOf(
                    RecommendedDestination(
                        Destination("kyoto", "Kyoto", "Japonya", "Tapınaklar, bahçeler ve sakin çay evleri"),
                        emptyList(),
                    ),
                ),
            ),
            onTabSelected = {},
            onQueryChange = {},
            onClearSearch = {},
            onPlanTrip = { _, _ -> },
            onOpenAssistant = {},
            onTripClick = {},
            onFilter = {},
            onCountry = {},
        )
    }
}
