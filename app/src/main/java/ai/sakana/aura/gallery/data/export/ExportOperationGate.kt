package ai.sakana.aura.gallery.data.export

import java.util.concurrent.atomic.AtomicBoolean

/** Prevents overlapping MediaStore exports/restores before their IO coroutines publish progress state. */
internal class ExportOperationGate {
    private val active = AtomicBoolean(false)

    fun tryAcquire(): Boolean = active.compareAndSet(false, true)

    fun release() {
        active.set(false)
    }
}
