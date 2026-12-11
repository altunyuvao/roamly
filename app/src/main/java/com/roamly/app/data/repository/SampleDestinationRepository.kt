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
        fun d(id: String, city: String, country: String, highlight: String, wiki: String, vararg tags: Interest) =
            Destination(id, city, country, highlight, wiki, tags.toSet())

        val CATALOG = listOf(
            d("paris", "Paris", "Fransa", "Müzeler, kafeler ve Seine kıyısında akşam yürüyüşleri", "Paris", Art, History, Food, Photography),
            d("rome", "Roma", "İtalya", "Antik kalıntılar, meydanlar ve efsane makarna", "Rome", History, Food, Art, Photography),
            d("barcelona", "Barselona", "İspanya", "Gaudí, sahil ve gece hayatı bir arada", "Barcelona", Art, Beach, Nightlife, Food),
            d("istanbul", "İstanbul", "Türkiye", "İki kıtada tarih, çarşılar ve boğaz manzarası", "Istanbul", History, Food, Photography, Nightlife),
            d("lisbon", "Lizbon", "Portekiz", "Tepelere kurulu sokaklar, tramvaylar ve pastel de nata", "Lisbon", Food, Photography, Nightlife, History),
            d("kyoto", "Kyoto", "Japonya", "Tapınaklar, bahçeler ve sakin çay evleri", "Kyoto", History, Nature, Photography, Art),
            d("tokyo", "Tokyo", "Japonya", "Neon sokaklar, sushi ve geleceğe dönük şehir", "Tokyo", Food, Nightlife, Concerts, Photography),
            d("cappadocia", "Kapadokya", "Türkiye", "Peri bacaları ve gün doğumunda balonlar", "Cappadocia", Nature, Adventure, Photography),
            d("reykjavik", "Reykjavik", "İzlanda", "Kuzey ışıkları, kaplıcalar ve volkanik manzaralar", "Reykjavík", Nature, Adventure, Photography),
            d("amsterdam", "Amsterdam", "Hollanda", "Kanallar, bisikletler ve dünyaca ünlü müzeler", "Amsterdam", Art, Nightlife, Festivals),
            d("prague", "Prag", "Çekya", "Masalsı eski şehir ve uygun fiyatlı bira kültürü", "Prague", History, Nightlife, Photography, Art),
            d("vienna", "Viyana", "Avusturya", "Klasik müzik, saraylar ve kahve evleri", "Vienna", Concerts, Art, History, Food),
            d("berlin", "Berlin", "Almanya", "Sokak sanatı, kulüpler ve tarihin izleri", "Berlin", Nightlife, Art, Concerts, Festivals, History),
            d("london", "Londra", "Birleşik Krallık", "Konserler, müzeler ve pub kültürü", "London", Concerts, Art, History, Nightlife),
            d("newyork", "New York", "ABD", "Broadway, galeriler ve hiç uyumayan sokaklar", "New York City", Concerts, Art, Food, Nightlife),
            d("dubrovnik", "Dubrovnik", "Hırvatistan", "Surlarla çevrili eski şehir ve Adriyatik kıyısı", "Dubrovnik", Beach, History, Photography),
            d("santorini", "Santorini", "Yunanistan", "Beyaz evler, gün batımı ve volkanik plajlar", "Santorini", Beach, Photography, Food),
            d("bali", "Bali", "Endonezya", "Pirinç terasları, plajlar ve sörf", "Bali", Beach, Nature, Adventure, Festivals),
            d("marrakech", "Marakeş", "Fas", "Renkli çarşılar, çöl turları ve baharat kokuları", "Marrakesh", History, Food, Adventure, Photography),
            d("cairo", "Kahire", "Mısır", "Piramitler, Nil ve binlerce yıllık tarih", "Cairo", History, Adventure, Photography),
            d("bangkok", "Bangkok", "Tayland", "Sokak yemekleri, tapınaklar ve hareketli gece pazarları", "Bangkok", Food, Nightlife, Festivals, Adventure),
            d("florence", "Floransa", "İtalya", "Rönesans sanatı, Toskana tepeleri ve gelato", "Florence", Art, History, Food),
            d("budapest", "Budapeşte", "Macaristan", "Termal hamamlar, Tuna kıyısı ve harabe barlar", "Budapest", Nightlife, History, Food, Photography),
            d("antalya", "Antalya", "Türkiye", "Turkuaz deniz, antik kentler ve Toros dağları", "Antalya", Beach, Nature, History),
            d("edinburgh", "Edinburgh", "Birleşik Krallık", "Kale, festivaller ve İskoç dağlarına kapı", "Edinburgh", Festivals, History, Nature, Concerts),
        )
    }
}
