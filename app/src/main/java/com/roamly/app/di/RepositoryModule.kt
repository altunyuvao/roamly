package com.roamly.app.di

import com.roamly.app.data.repository.AiPlanRepositoryImpl
import com.roamly.app.data.repository.AuthRepositoryImpl
import com.roamly.app.data.repository.InterestsRepositoryImpl
import com.roamly.app.data.repository.ProfileRepositoryImpl
import com.roamly.app.data.repository.TripRepositoryImpl
import com.roamly.app.domain.repository.TripRepository
import com.roamly.app.domain.repository.InterestsRepository
import com.roamly.app.data.repository.SampleDestinationRepository
import com.roamly.app.domain.repository.AiPlanRepository
import com.roamly.app.domain.repository.AuthRepository
import com.roamly.app.domain.repository.DestinationRepository
import com.roamly.app.domain.repository.ProfileRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindDestinationRepository(impl: SampleDestinationRepository): DestinationRepository

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindProfileRepository(impl: ProfileRepositoryImpl): ProfileRepository

    @Binds
    @Singleton
    abstract fun bindInterestsRepository(impl: InterestsRepositoryImpl): InterestsRepository

    @Binds
    @Singleton
    abstract fun bindTripRepository(impl: TripRepositoryImpl): TripRepository

    @Binds
    @Singleton
    abstract fun bindAiPlanRepository(impl: AiPlanRepositoryImpl): AiPlanRepository

    @Binds
    @Singleton
    abstract fun bindAssistantRepository(
        impl: com.roamly.app.data.repository.AssistantRepositoryImpl,
    ): com.roamly.app.domain.repository.AssistantRepository

    @Binds
    @Singleton
    abstract fun bindPlaceSearchRepository(
        impl: com.roamly.app.data.repository.PlaceSearchRepositoryImpl,
    ): com.roamly.app.domain.repository.PlaceSearchRepository

    @Binds
    @Singleton
    abstract fun bindBuddyRepository(
        impl: com.roamly.app.data.repository.BuddyRepositoryImpl,
    ): com.roamly.app.domain.repository.BuddyRepository

    @Binds
    @Singleton
    abstract fun bindChatRepository(
        impl: com.roamly.app.data.repository.ChatRepositoryImpl,
    ): com.roamly.app.domain.repository.ChatRepository

    @Binds
    @Singleton
    abstract fun bindExpenseRepository(
        impl: com.roamly.app.data.repository.ExpenseRepositoryImpl,
    ): com.roamly.app.domain.repository.ExpenseRepository

    @Binds
    @Singleton
    abstract fun bindWeatherRepository(
        impl: com.roamly.app.data.repository.WeatherRepositoryImpl,
    ): com.roamly.app.domain.repository.WeatherRepository

    @Binds
    @Singleton
    abstract fun bindEventsRepository(impl: com.roamly.app.data.repository.EventsRepositoryImpl): com.roamly.app.domain.repository.EventsRepository
}
