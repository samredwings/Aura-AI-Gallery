package ai.sakana.aura.gallery.presentation

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.HashSet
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
    private val disposed = WeakIdentitySet<T>()
    // Compose may retain a Bitmap in a painter/display list after its composition is disposed.
    // Such resources must be released by reachability/GC, never by an eager recycle() call.
    private val rendererOwned = WeakIdentitySet<T>()

    fun retain(resource: T) {
        synchronized(lock) {
            check(resource !in disposalRequested && resource !in disposed) {
                "Cannot retain a resource after its disposal was requested."
            }
            leaseCounts[resource] = (leaseCounts[resource] ?: 0) + 1
        }
    }

    /** Marks a resource that has been handed to a UI renderer whose final draw is not observable here. */
    fun markRendererOwned(resource: T) {
        synchronized(lock) {
            check(resource !in disposalRequested && resource !in disposed) {
                "Cannot expose a resource after its disposal was requested."
            }
            rendererOwned.add(resource)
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
                resource in rendererOwned -> false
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


/** Keeps idempotent-disposal history without retaining recycled resources for the ViewModel life. */
private class WeakIdentitySet<T : Any> {
    private val queue = ReferenceQueue<T>()
    private val entries = HashSet<IdentityWeakReference<T>>()

    operator fun contains(value: T): Boolean {
        reap()
        return entries.contains(IdentityWeakReference(value))
    }

    fun add(value: T) {
        reap()
        entries.add(IdentityWeakReference(value, queue))
    }

    private fun reap() {
        while (true) {
            @Suppress("UNCHECKED_CAST")
            val stale = queue.poll() as IdentityWeakReference<T>? ?: return
            entries.remove(stale)
        }
    }
}

private class IdentityWeakReference<T : Any>(
    value: T,
    queue: ReferenceQueue<T>? = null,
) : WeakReference<T>(value, queue) {
    private val identityHash = System.identityHashCode(value)

    override fun hashCode(): Int = identityHash

    override fun equals(other: Any?): Boolean =
        other is IdentityWeakReference<*> && get()?.let { it === other.get() } == true
}
