package com.puncturepro.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SmokeModule {
    @Provides
    @Singleton
    fun greeting(): String = "ok"
}
