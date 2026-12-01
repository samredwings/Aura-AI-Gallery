package ai.sakana.aura.gallery.data.agent

import android.app.Service
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentModelForegroundServicePolicyTest {
    @Test
    fun usesDataSyncTypeForAndroidQAndLater() {
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            AgentModelForegroundServicePolicy.serviceTypeForSdk(34),
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            AgentModelForegroundServicePolicy.serviceTypeForSdk(35),
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            AgentModelForegroundServicePolicy.serviceTypeForSdk(36),
        )
    }

    @Test
    fun leavesServiceTypeUnspecifiedBeforeAndroidQ() {
        assertEquals(0, AgentModelForegroundServicePolicy.serviceTypeForSdk(28))
    }
}
