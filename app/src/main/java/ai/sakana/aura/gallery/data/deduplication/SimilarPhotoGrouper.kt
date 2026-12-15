package ai.sakana.aura.gallery.data.deduplication

import ai.sakana.aura.gallery.data.local.MediaItemEntity
import kotlin.math.abs
import kotlin.math.max

data class HashedMedia(val item: MediaItemEntity, val hash: Long)

data class SimilarMember(val item: MediaItemEntity, val distanceToKeep: Int)

data class SimilarGroup(
    val members: List<SimilarMember>,
    val recommendedKeepUri: String,
) {
    val count: Int get() = members.size
    val maxDistance: Int get() = members.maxOf { it.distanceToKeep }
    /** True when every member is within the "duplicate" threshold of the recommended copy. */
    val isNearExact: Boolean get() = maxDistance <= HammingDistance.DUPLICATE_MAX
}

/** Disjoint-set with path compression (iterative) and union by size. */
class DisjointSet(size: Int) {
    private val parent = IntArray(size) { it }
    private val sizes = IntArray(size) { 1 }

    fun find(x: Int): Int {
        var root = x
        while (parent[root] != root) root = parent[root]
        var node = x
        while (parent[node] != root) { val next = parent[node]; parent[node] = root; node = next }
        return root
    }

    fun union(a: Int, b: Int) {
        var ra = find(a)
        var rb = find(b)
        if (ra == rb) return
        if (sizes[ra] < sizes[rb]) { val t = ra; ra = rb; rb = t }
        parent[rb] = ra
        sizes[ra] += sizes[rb]
    }
}

/**
 * Groups perceptually similar media transitively: if A~B and A~C then A, B and C share a group even
 * when B and C are farther apart than the threshold.
 */
object SimilarPhotoGrouper {
    /** Aspect ratios must agree within 20%. Absolute size is NOT compared, so resized copies still match. */
    const val MAX_ASPECT_DIFFERENCE: Double = 0.20

    private fun isVideo(item: MediaItemEntity) = item.mediaType == "VIDEO" || item.mimeType.orEmpty().startsWith("video/")

    fun canCompare(a: MediaItemEntity, b: MediaItemEntity): Boolean {
        if (isVideo(a) != isVideo(b)) return false
        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) return false
        val ra = a.width.toDouble() / a.height
        val rb = b.width.toDouble() / b.height
        return abs(ra - rb) / max(ra, rb) <= MAX_ASPECT_DIFFERENCE
    }

    fun group(hashed: List<HashedMedia>, threshold: Int = HammingDistance.SIMILAR_MAX): List<SimilarGroup> {
        val usable = hashed.filterNot { DHash.isDegenerate(it.hash) }
        val sets = DisjointSet(usable.size)
        // Collapse identical hashes before LSH. Compare identical-hash items directly so
        // aspect-ratio constraints still apply to every pair and union-find semantics stay intact.
        val partitions = usable.indices.groupBy { isVideo(usable[it].item) }.values
        for (indices in partitions) {
            val identicalHashGroups = indices.groupBy { usable[it].hash }
            for (sameHashIndices in identicalHashGroups.values) {
                for (leftIndex in 0 until sameHashIndices.lastIndex) {
                    val left = sameHashIndices[leftIndex]
                    for (rightIndex in leftIndex + 1 until sameHashIndices.size) {
                        val right = sameHashIndices[rightIndex]
                        if (canCompare(usable[left].item, usable[right].item)) sets.union(left, right)
                    }
                }
            }

            val uniqueIndices = identicalHashGroups.values.map { it.first() }
            if (uniqueIndices.size < 2) continue
            val uniqueHashes = uniqueIndices.map { usable[it].hash }
            for ((left, right) in DHashLshCandidateGenerator.candidates(uniqueHashes, threshold)) {
                val a = usable[uniqueIndices[left]]
                val b = usable[uniqueIndices[right]]
                if (HammingDistance.distance(a.hash, b.hash) <= threshold && canCompare(a.item, b.item)) {
                    sets.union(uniqueIndices[left], uniqueIndices[right])
                }
            }
        }
        return usable.indices.groupBy { sets.find(it) }.values
            .filter { it.size > 1 }
            .map { indices ->
                val members = indices.map { usable[it] }
                val keep = DuplicateKeepPolicy.recommend(members.map { it.item })
                val keepHash = members.first { it.item.contentUri == keep.contentUri }.hash
                val ordered = members
                    .map { SimilarMember(it.item, HammingDistance.distance(it.hash, keepHash)) }
                    .sortedWith(compareBy<SimilarMember> { it.item.contentUri != keep.contentUri }.thenBy { it.distanceToKeep }.thenBy { it.item.id })
                SimilarGroup(ordered, keep.contentUri)
            }
            .sortedWith(compareByDescending<SimilarGroup> { it.count }.thenBy { it.recommendedKeepUri })
    }
}
