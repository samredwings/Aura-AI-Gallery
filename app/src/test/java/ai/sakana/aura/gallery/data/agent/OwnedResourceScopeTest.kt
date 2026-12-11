package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class OwnedResourceScopeTest {
    @Test
    fun closesOwnedResourcesOnceInReverseAcquisitionOrder() {
        val first = Any()
        val second = Any()
        val third = Any()
        val disposed = mutableListOf<Any>()
        val scope = OwnedResourceScope<Any>(disposed::add)

        scope.own(first)
        scope.own(second)
        scope.own(first)
        scope.own(third)
        scope.close()
        scope.close()

        assertEquals(listOf(third, second, first), disposed)
    }

    @Test
    fun transferredResourceIsNotDisposedByScope() {
        val temporary = Any()
        val result = Any()
        val disposed = mutableListOf<Any>()
        val scope = OwnedResourceScope<Any>(disposed::add)

        scope.own(temporary)
        val ownedResult = scope.own(result)
        val returned = scope.transfer(ownedResult)
        scope.close()

        assertSame(result, returned)
        assertEquals(listOf(temporary), disposed)
    }
}
