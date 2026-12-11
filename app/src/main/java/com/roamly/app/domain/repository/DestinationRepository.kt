package com.roamly.app.domain.repository

import com.roamly.app.model.Destination
import kotlinx.coroutines.flow.Flow

interface DestinationRepository {
    fun popularDestinations(): Flow<List<Destination>>
}
