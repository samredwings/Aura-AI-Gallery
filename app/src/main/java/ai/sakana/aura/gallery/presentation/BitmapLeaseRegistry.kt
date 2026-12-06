package ai.sakana.aura.gallery.presentation

import java.util.Collections
import java.util.IdentityHashMap

/**
 * Coordinates preview-resource disposal with asynchronous users such as OCR and inpainting.
 * Owners request disposal when their UI lifetime ends; the resource is recycled after its final
 * operation releases its lease. Identity semantics are intentional for mutable bitmap instances.
 */
internal class BitmapLeaseRegistry<T : Any>(
    private val dispose: (T) -> Unit,
) {
    private val lock = Any()
    private val leaseCounts = IdentityHashMap<T, Int>()
    private val disposalRequested = identitySet<T>()
    private val disposed = identitySet<T>()

    fun retain(resource: T) {
        synchronized(lock) {
            check(resource !in disposalRequested && resource !in disposed) {
                "Cannot retain a resource after its disposal was requested."
            }
            leaseCounts[resource] = (leaseCounts[resource] ?: 0) + 1
        }
    }

    fun release(resource: T) {
        val shouldDispose = synchronized(lock) {
            val current = leaseCounts[resource]
                ?: error("Cannot release a resource without an active lease.")
            if (current > 1) {
                leaseCounts[resource] = current - 1
                false
            } else {
                leaseCounts.remove(resource)
                if (disposalRequested.remove(resource)) {
                    disposed.add(resource)
                    true
                } else {
                    false
                }
            }
        }
        if (shouldDispose) dispose(resource)
    }

    fun disposeWhenUnused(resource: T) {
        val shouldDispose = synchronized(lock) {
            when {
                resource in disposed || resource in disposalRequested -> false
                leaseCounts.containsKey(resource) -> {
                    disposalRequested.add(resource)
                    false
                }
                else -> {
                    disposed.add(resource)
                    true
                }
            }
        }
        if (shouldDispose) dispose(resource)
    }

    private companion object {
        fun <T : Any> identitySet(): MutableSet<T> =
            Collections.newSetFromMap(IdentityHashMap<T, Boolean>())
    }
}
