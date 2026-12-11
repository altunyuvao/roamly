package com.roamly.app.data.repository

import com.roamly.app.domain.repository.DestinationRepository
import com.roamly.app.model.Destination
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

/** Static placeholder data until a real backend is connected. */
class SampleDestinationRepository @Inject constructor() : DestinationRepository {

    override fun popularDestinations(): Flow<List<Destination>> = flowOf(
        listOf(
            Destination("lisbon", "Lizbon", "Portekiz", "Güneşli tepeler, tramvaylar ve pastel de nata"),
            Destination("kyoto", "Kyoto", "Japonya", "Tapınaklar, bahçeler ve sakin çay evleri"),
            Destination("cappadocia", "Kapadokya", "Türkiye", "Peri bacaları ve gün doğumunda balonlar"),
            Destination("reykjavik", "Reykjavik", "İzlanda", "Kuzey ışıkları ve kaplıcalar"),
        ),
    )
}
