package com.roamly.app.data

import com.roamly.app.data.repository.SampleDestinationRepository
import com.roamly.app.ui.home.HomeViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationCatalogTest {

    private val catalog = runBlocking { SampleDestinationRepository().popularDestinations().first() }

    @Test fun `katalog dolu ve kimlikler benzersiz`() {
        assertTrue(catalog.size >= 10)
        assertEquals(catalog.size, catalog.map { it.id }.toSet().size)
    }

    @Test fun `her destinasyonun adi, ulkesi ve en az bir ilgi alani var`() {
        catalog.forEach {
            assertTrue("${it.id}: sehir", it.city.isNotBlank())
            assertTrue("${it.id}: ulke", it.country.isNotBlank() && it.countryEn.isNotBlank())
            assertTrue("${it.id}: aciklama", it.highlight.isNotBlank())
            assertTrue("${it.id}: ilgi alani", it.tags.isNotEmpty())
        }
    }

    @Test fun `ana sayfadaki her ulke kartinin kendi fotografi (simgesi) tanimli`() {
        // Kart fotografsiz kalmasin: katalogdaki her ulke icin bir simge yapi eslesmeli.
        val missing = catalog.map { it.countryEn }.toSet() - HomeViewModel.COUNTRY_LANDMARKS.keys
        assertTrue("Simgesi olmayan ulkeler: $missing", missing.isEmpty())
    }
}
