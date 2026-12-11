package ai.sakana.aura.gallery.data.agent

import java.util.IdentityHashMap

/**
 * Tracks temporary resources by identity and releases them in reverse acquisition order.
 * [transfer] hands a resource to the caller so it survives scope cleanup.
 *
 * This is deliberately operation-local and not thread-safe: callers must use it from one worker.
 */
internal class OwnedResourceScope<T : Any>(
    private val dispose: (T) -> Unit,
) : AutoCloseable {
    private val owned = IdentityHashMap<T, Unit>()
    private var closed = false

    fun <R : T> own(resource: R): R {
        check(!closed) { "Cannot add a resource after the scope is closed." }
        owned[resource] = Unit
        return resource
    }

    fun transfer(resource: T): T {
        check(!closed) { "Cannot transfer a resource after the scope is closed." }
        check(owned.remove(resource) != null) { "Cannot transfer a resource not owned by this scope." }
        return resource
    }

    override fun close() {
        if (closed) return
        closed = true
        val resources = owned.keys.toList().asReversed()
        owned.clear()
        var failure: Throwable? = null
        resources.forEach { resource ->
            try {
                dispose(resource)
            } catch (error: Throwable) {
                if (failure == null) failure = error else failure?.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }
}
