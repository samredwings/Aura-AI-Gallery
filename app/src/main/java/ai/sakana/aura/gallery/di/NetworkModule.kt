package ai.sakana.aura.gallery.di

import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideConnectionPool(): ConnectionPool = ConnectionPool(4, 5, TimeUnit.MINUTES)

    @Provides
    @Singleton
    fun provideOkHttpClient(connectionPool: ConnectionPool): OkHttpClient = OkHttpClient.Builder()
        .connectionPool(connectionPool)
        .connectTimeout(ColabBridgeClient.CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(ColabBridgeClient.READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .writeTimeout(ColabBridgeClient.WRITE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .callTimeout(ColabBridgeClient.INFERENCE_CALL_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        // Image-generation POSTs are expensive and may not be idempotent. Never replay them
        // automatically after an ambiguous transport failure.
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}
