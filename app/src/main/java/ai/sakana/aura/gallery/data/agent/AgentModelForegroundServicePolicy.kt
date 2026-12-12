package ai.sakana.aura.gallery.data.agent

import android.annotation.SuppressLint
import android.content.pm.ServiceInfo
import android.os.Build

/** Android 14+ requires a concrete foreground-service type for long-running WorkManager jobs. */
internal object AgentModelForegroundServicePolicy {
    @SuppressLint("InlinedApi")
    fun serviceTypeForSdk(sdkInt: Int): Int =
        if (sdkInt >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
}
