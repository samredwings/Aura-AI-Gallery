package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BitmapLeaseRegistryTest {
    @Test
    fun disposesImmediatelyWhenNoOperationOwnsTheBitmap() {
        val bitmap = Any()
        val disposed = mutableListOf<Any>()
        val registry = BitmapLeaseRegistry<Any>(disposed::add)

        registry.disposeWhenUnused(bitmap)

        assertEquals(listOf(bitmap), disposed)
    }

    @Test
    fun defersDisposalUntilEveryActiveOperationReleasesItsLease() {
        val bitmap = Any()
        val disposed = mutableListOf<Any>()
        val registry = BitmapLeaseRegistry<Any>(disposed::add)

        registry.retain(bitmap)
        registry.retain(bitmap)
        registry.disposeWhenUnused(bitmap)

        assertEquals(emptyList<Any>(), disposed)

        registry.release(bitmap)
        assertEquals(emptyList<Any>(), disposed)

        registry.release(bitmap)
        assertEquals(listOf(bitmap), disposed)
    }

    @Test
    fun repeatedDisposeRequestsDoNotDisposeTheSameBitmapTwice() {
        val bitmap = Any()
        val disposed = mutableListOf<Any>()
        val registry = BitmapLeaseRegistry<Any>(disposed::add)

        registry.disposeWhenUnused(bitmap)
        registry.disposeWhenUnused(bitmap)

        assertEquals(listOf(bitmap), disposed)
    }

    @Test
    fun cannotAcquireANewLeaseAfterDisposalWasRequested() {
        val bitmap = Any()
        val registry = BitmapLeaseRegistry<Any> {}

        registry.retain(bitmap)
        registry.disposeWhenUnused(bitmap)

        assertThrows(IllegalStateException::class.java) {
            registry.retain(bitmap)
        }
    }

    @Test
    fun doesNotRecycleRendererOwnedBitmapAfterItsFinalAsyncLeaseEnds() {
        val bitmap = Any()
        val disposed = mutableListOf<Any>()
        val registry = BitmapLeaseRegistry<Any>(disposed::add)

        registry.retain(bitmap)
        registry.markRendererOwned(bitmap)
        registry.disposeWhenUnused(bitmap)
        registry.release(bitmap)

        assertEquals(emptyList<Any>(), disposed)
    }

    @Test
    fun unbalancedReleaseIsRejected() {
        val registry = BitmapLeaseRegistry<Any> {}

        assertThrows(IllegalStateException::class.java) {
            registry.release(Any())
        }
    }
}
