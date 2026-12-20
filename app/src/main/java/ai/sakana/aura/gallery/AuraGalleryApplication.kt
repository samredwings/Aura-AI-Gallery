package ai.sakana.aura.gallery

import android.app.Application
import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import android.os.Process
import android.system.Os
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.SingletonImageLoader
import coil3.request.crossfade
import dagger.hilt.android.HiltAndroidApp
import ai.sakana.aura.gallery.diagnostics.DiagnosticFileTree
import ai.sakana.aura.gallery.diagnostics.DiagnosticLogStore
import ai.sakana.aura.gallery.diagnostics.CrashRecoveryStore
import ai.sakana.aura.gallery.diagnostics.NoOpCrashReporter
import ai.sakana.aura.gallery.diagnostics.PerformanceMetrics
import java.io.File
import timber.log.Timber
import okio.Path.Companion.toOkioPath
import javax.inject.Inject

@HiltAndroidApp
class AuraGalleryApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        // ORT reads this process environment before its first OrtEnvironment is created.
        // The manifest also removes its Android telemetry initializer as a second guard.
        Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
        super.onCreate()
        // Persist every app-owned Timber priority in every build variant. DebugTree only mirrors
        // entries to logcat during development; the private file tree is always enabled.
        Timber.plant(DiagnosticFileTree(File(filesDir, "diagnostics/" + DiagnosticLogStore.CURRENT_LOG_NAME)))
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        Timber.i(
            "Aura diagnostics initialized: version=%s build=%s sdk=%d",
            BuildConfig.VERSION_NAME,
            if (BuildConfig.DEBUG) "debug" else "release",
            android.os.Build.VERSION.SDK_INT,
        )
        PerformanceMetrics.markProcessStart()
        installUncaughtExceptionHandler()
    }

    private fun installUncaughtExceptionHandler() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Timber.e(throwable, "Uncaught exception on thread %s", thread.name)
            NoOpCrashReporter.recordUncaughtException(thread, throwable)
            runCatching { CrashRecoveryStore(this).markFatalCrash() }
                .onFailure { Timber.e(it, "Unable to persist crash recovery marker") }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context.applicationContext)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context.applicationContext, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(context.cacheDir, "coil_image_cache").toOkioPath())
                    .maxSizeBytes(256L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
}
