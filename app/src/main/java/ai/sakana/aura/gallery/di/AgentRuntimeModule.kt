package ai.sakana.aura.gallery.di

import ai.sakana.aura.gallery.data.agent.AgentConversationRuntime
import ai.sakana.aura.gallery.data.agent.LiteRtAgentConversationRuntime
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AgentRuntimeModule {
    @Binds
    @Singleton
    abstract fun bindAgentConversationRuntime(
        implementation: LiteRtAgentConversationRuntime,
    ): AgentConversationRuntime
}
