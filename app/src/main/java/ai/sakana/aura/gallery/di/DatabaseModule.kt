package ai.sakana.aura.gallery.di

import android.content.Context
import androidx.room.Room
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.MediaItemDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AuraGalleryDatabase =
        Room.databaseBuilder(context, AuraGalleryDatabase::class.java, "aura_gallery.db")
            .addMigrations(
                AuraGalleryDatabase.MIGRATION_1_2,
                AuraGalleryDatabase.MIGRATION_2_3,
                AuraGalleryDatabase.MIGRATION_3_4,
                AuraGalleryDatabase.MIGRATION_4_5,
                AuraGalleryDatabase.MIGRATION_5_6,
                AuraGalleryDatabase.MIGRATION_6_7,
                AuraGalleryDatabase.MIGRATION_7_8,
                AuraGalleryDatabase.MIGRATION_8_9,
                AuraGalleryDatabase.MIGRATION_9_10,
                AuraGalleryDatabase.MIGRATION_10_11,
                AuraGalleryDatabase.MIGRATION_11_12,
                AuraGalleryDatabase.MIGRATION_12_13,
                AuraGalleryDatabase.MIGRATION_13_14,
                AuraGalleryDatabase.MIGRATION_14_15,
                AuraGalleryDatabase.MIGRATION_15_16,
                AuraGalleryDatabase.MIGRATION_16_17,
                AuraGalleryDatabase.MIGRATION_17_18,
                AuraGalleryDatabase.MIGRATION_18_19,
                AuraGalleryDatabase.MIGRATION_19_20,
                AuraGalleryDatabase.MIGRATION_20_21,
            )
            .build()

    @Provides
    fun provideMediaItemDao(database: AuraGalleryDatabase): MediaItemDao = database.mediaItemDao()

    @Provides
    fun provideEditHistoryDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.EditHistoryDao =
        database.editHistoryDao()

    @Provides
    fun provideMediaVersionDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.MediaVersionDao =
        database.mediaVersionDao()

    @Provides
    fun provideAgentSkillDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.AgentSkillDao =
        database.agentSkillDao()

    @Provides
    fun provideAgentMemoryDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.AgentMemoryDao =
        database.agentMemoryDao()

    @Provides
    fun provideAgentMessageDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.AgentMessageDao =
        database.agentMessageDao()

    @Provides
    fun provideAgentPendingActionDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.AgentPendingActionDao =
        database.agentPendingActionDao()

    @Provides
    fun provideAgentEditJobDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.AgentEditJobDao =
        database.agentEditJobDao()

    @Provides
    fun provideGenerationIntelligenceDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.GenerationIntelligenceDao =
        database.generationIntelligenceDao()

    @Provides
    fun provideMediaRecognitionDao(database: AuraGalleryDatabase): ai.sakana.aura.gallery.data.local.MediaRecognitionDao =
        database.mediaRecognitionDao()
}
