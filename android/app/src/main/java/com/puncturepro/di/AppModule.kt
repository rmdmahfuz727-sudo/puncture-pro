package com.puncturepro.di

import android.content.Context
import androidx.room.Room
import com.puncturepro.BuildConfig
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.remote.SupabaseClient
import com.puncturepro.data.remote.SupabaseConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideSupabaseConfig(): SupabaseConfig =
        SupabaseConfig(BuildConfig.SUPABASE_URL.trim(), BuildConfig.SUPABASE_ANON_KEY.trim())

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        isLenient = true
    }

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient = HttpClient(OkHttp) {
        expectSuccess = false
        install(ContentNegotiation) { json(json) }
        install(WebSockets)
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 30_000
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ProDatabase =
        Room.databaseBuilder(context, ProDatabase::class.java, ProDatabase.NAME)
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun businessDao(db: ProDatabase) = db.businessDao()
    @Provides fun profileDao(db: ProDatabase) = db.profileDao()
    @Provides fun serviceDao(db: ProDatabase) = db.serviceDao()
    @Provides fun productDao(db: ProDatabase) = db.productDao()
    @Provides fun customerDao(db: ProDatabase) = db.customerDao()
    @Provides fun salesDao(db: ProDatabase) = db.salesDao()
    @Provides fun expenseDao(db: ProDatabase) = db.expenseDao()
    @Provides fun movementDao(db: ProDatabase) = db.movementDao()
    @Provides fun auditDao(db: ProDatabase) = db.auditDao()
    @Provides fun notificationDao(db: ProDatabase) = db.notificationDao()
    @Provides fun outboxDao(db: ProDatabase) = db.outboxDao()
    @Provides fun metaDao(db: ProDatabase) = db.metaDao()
}
