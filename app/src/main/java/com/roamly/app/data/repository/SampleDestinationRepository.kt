package com.roamly.app.data.repository

import com.roamly.app.domain.repository.DestinationRepository
import com.roamly.app.model.Destination
import com.roamly.app.model.Interest
import com.roamly.app.model.Interest.Adventure
import com.roamly.app.model.Interest.Art
import com.roamly.app.model.Interest.Beach
import com.roamly.app.model.Interest.Concerts
import com.roamly.app.model.Interest.Festivals
import com.roamly.app.model.Interest.Food
import com.roamly.app.model.Interest.History
import com.roamly.app.model.Interest.Nature
import com.roamly.app.model.Interest.Nightlife
import com.roamly.app.model.Interest.Photography
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

/**
 * A hand-picked list of well-loved destinations. The home screen ranks it by the user's interests
 * (each entry lists what it is good for) and falls back to this order when none are set.
 */
class SampleDestinationRepository @Inject constructor() : DestinationRepository {

    override fun popularDestinations(): Flow<List<Destination>> = flowOf(CATALOG)

    private companion object {
        fun d(
            id: String, city: String, country: String, highlight: String, wiki: String,
            cityEn: String, countryEn: String, countryWiki: String, highlightEn: String,
            vararg tags: Interest,
        ) = Destination(id, city, country, highlight, wiki, tags.toSet(), cityEn, countryEn, highlightEn, countryWiki)

        val CATALOG = listOf(
            d("paris", "Paris", "Fransa", "Müzeler, kafeler ve Seine kıyısında akşam yürüyüşleri", "Paris", "Paris", "France", "France", "Museums, cafés and evening walks along the Seine", Art, History, Food, Photography),
            d("rome", "Roma", "İtalya", "Antik kalıntılar, meydanlar ve efsane makarna", "Rome", "Rome", "Italy", "Italy", "Ancient ruins, piazzas and legendary pasta", History, Food, Art, Photography),
            d("barcelona", "Barselona", "İspanya", "Gaudí, sahil ve gece hayatı bir arada", "Barcelona", "Barcelona", "Spain", "Spain", "Gaudí, beaches and nightlife in one place", Art, Beach, Nightlife, Food),
            d("istanbul", "İstanbul", "Türkiye", "İki kıtada tarih, çarşılar ve boğaz manzarası", "Istanbul", "Istanbul", "Türkiye", "Turkey", "History, bazaars and Bosphorus views on two continents", History, Food, Photography, Nightlife),
            d("lisbon", "Lizbon", "Portekiz", "Tepelere kurulu sokaklar, tramvaylar ve pastel de nata", "Lisbon", "Lisbon", "Portugal", "Portugal", "Hillside streets, trams and pastel de nata", Food, Photography, Nightlife, History),
            d("kyoto", "Kyoto", "Japonya", "Tapınaklar, bahçeler ve sakin çay evleri", "Kyoto", "Kyoto", "Japan", "Japan", "Temples, gardens and quiet tea houses", History, Nature, Photography, Art),
            d("tokyo", "Tokyo", "Japonya", "Neon sokaklar, sushi ve geleceğe dönük şehir", "Tokyo", "Tokyo", "Japan", "Japan", "Neon streets, sushi and a city from the future", Food, Nightlife, Concerts, Photography),
            d("cappadocia", "Kapadokya", "Türkiye", "Peri bacaları ve gün doğumunda balonlar", "Cappadocia", "Cappadocia", "Türkiye", "Turkey", "Fairy chimneys and balloons at sunrise", Nature, Adventure, Photography),
            d("reykjavik", "Reykjavik", "İzlanda", "Kuzey ışıkları, kaplıcalar ve volkanik manzaralar", "Reykjavík", "Reykjavik", "Iceland", "Iceland", "Northern lights, hot springs and volcanic landscapes", Nature, Adventure, Photography),
            d("amsterdam", "Amsterdam", "Hollanda", "Kanallar, bisikletler ve dünyaca ünlü müzeler", "Amsterdam", "Amsterdam", "Netherlands", "Netherlands", "Canals, bikes and world-famous museums", Art, Nightlife, Festivals),
            d("prague", "Prag", "Çekya", "Masalsı eski şehir ve uygun fiyatlı bira kültürü", "Prague", "Prague", "Czechia", "Czech Republic", "A fairytale old town and affordable beer culture", History, Nightlife, Photography, Art),
            d("vienna", "Viyana", "Avusturya", "Klasik müzik, saraylar ve kahve evleri", "Vienna", "Vienna", "Austria", "Austria", "Classical music, palaces and coffeehouses", Concerts, Art, History, Food),
            d("berlin", "Berlin", "Almanya", "Sokak sanatı, kulüpler ve tarihin izleri", "Berlin", "Berlin", "Germany", "Germany", "Street art, clubs and traces of history", Nightlife, Art, Concerts, Festivals, History),
            d("london", "Londra", "Birleşik Krallık", "Konserler, müzeler ve pub kültürü", "London", "London", "United Kingdom", "United Kingdom", "Concerts, museums and pub culture", Concerts, Art, History, Nightlife),
            d("newyork", "New York", "ABD", "Broadway, galeriler ve hiç uyumayan sokaklar", "New York City", "New York", "USA", "United States", "Broadway, galleries and streets that never sleep", Concerts, Art, Food, Nightlife),
            d("dubrovnik", "Dubrovnik", "Hırvatistan", "Surlarla çevrili eski şehir ve Adriyatik kıyısı", "Dubrovnik", "Dubrovnik", "Croatia", "Croatia", "A walled old town on the Adriatic coast", Beach, History, Photography),
            d("santorini", "Santorini", "Yunanistan", "Beyaz evler, gün batımı ve volkanik plajlar", "Santorini", "Santorini", "Greece", "Greece", "White houses, sunsets and volcanic beaches", Beach, Photography, Food),
            d("bali", "Bali", "Endonezya", "Pirinç terasları, plajlar ve sörf", "Bali", "Bali", "Indonesia", "Indonesia", "Rice terraces, beaches and surfing", Beach, Nature, Adventure, Festivals),
            d("marrakech", "Marakeş", "Fas", "Renkli çarşılar, çöl turları ve baharat kokuları", "Marrakesh", "Marrakech", "Morocco", "Morocco", "Colourful souks, desert tours and the scent of spices", History, Food, Adventure, Photography),
            d("cairo", "Kahire", "Mısır", "Piramitler, Nil ve binlerce yıllık tarih", "Cairo", "Cairo", "Egypt", "Egypt", "Pyramids, the Nile and thousands of years of history", History, Adventure, Photography),
            d("bangkok", "Bangkok", "Tayland", "Sokak yemekleri, tapınaklar ve hareketli gece pazarları", "Bangkok", "Bangkok", "Thailand", "Thailand", "Street food, temples and busy night markets", Food, Nightlife, Festivals, Adventure),
            d("florence", "Floransa", "İtalya", "Rönesans sanatı, Toskana tepeleri ve gelato", "Florence", "Florence", "Italy", "Italy", "Renaissance art, Tuscan hills and gelato", Art, History, Food),
            d("budapest", "Budapeşte", "Macaristan", "Termal hamamlar, Tuna kıyısı ve harabe barlar", "Budapest", "Budapest", "Hungary", "Hungary", "Thermal baths, the Danube and ruin bars", Nightlife, History, Food, Photography),
            d("antalya", "Antalya", "Türkiye", "Turkuaz deniz, antik kentler ve Toros dağları", "Antalya", "Antalya", "Türkiye", "Turkey", "Turquoise sea, ancient cities and the Taurus mountains", Beach, Nature, History),
            d("edinburgh", "Edinburgh", "Birleşik Krallık", "Kale, festivaller ve İskoç dağlarına kapı", "Edinburgh", "Edinburgh", "United Kingdom", "United Kingdom", "A castle, festivals and the gateway to the Highlands", Festivals, History, Nature, Concerts),
        )
    }
}
