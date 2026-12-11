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
    private val identities = IdentityHashMap<T, Boolean>()
    private val resourcesInAcquisitionOrder = ArrayList<T>()
    private var closed = false

    fun <R : T> own(resource: R): R {
        check(!closed) { "Cannot add a resource after the scope is closed." }
        if (!identities.containsKey(resource)) {
            identities[resource] = true
            resourcesInAcquisitionOrder += resource
        }
        return resource
    }

    fun transfer(resource: T): T {
        check(!closed) { "Cannot transfer a resource after the scope is closed." }
        check(identities.remove(resource) != null) { "Cannot transfer a resource not owned by this scope." }
        val index = resourcesInAcquisitionOrder.indexOfFirst { it === resource }
        if (index >= 0) resourcesInAcquisitionOrder.removeAt(index)
        return resource
    }

    override fun close() {
        if (closed) return
        closed = true

        val resources = resourcesInAcquisitionOrder.asReversed().toList()
        resourcesInAcquisitionOrder.clear()
        identities.clear()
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
