package ai.sakana.aura.gallery.domain.agent

import java.io.File
import java.security.MessageDigest

/**
 * One-use consent for a single exact remote upload. It is intentionally short lived and binds
 * the source bytes, reviewed effect parameters/mask, provider, operation and byte ceiling.
 */
data class AgentRemoteUploadApproval(
    val operationId: String,
    val providerId: String,
    val sourceSha256: String,
    val effectSha256: String,
    val maxUploadBytes: Long,
    val approvedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val approvalSha256: String,
)

object AgentRemoteUploadApprovalPolicy {
    const val DEFAULT_TTL_MILLIS = 120_000L
    private val SHA256 = Regex("[a-f0-9]{64}")

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Length-prefixes fields before hashing so delimiters inside user text cannot collide. */
    fun effectDigest(vararg components: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        components.forEach { component ->
            val bytes = component.toByteArray(Charsets.UTF_8)
            digest.update(
                byteArrayOf(
                    (bytes.size ushr 24).toByte(),
                    (bytes.size ushr 16).toByte(),
                    (bytes.size ushr 8).toByte(),
                    bytes.size.toByte(),
                ),
            )
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun issue(
        operationId: String,
        providerId: String,
        sourceSha256: String,
        effectSha256: String,
        maxUploadBytes: Long,
        nowEpochMillis: Long = System.currentTimeMillis(),
        ttlMillis: Long = DEFAULT_TTL_MILLIS,
    ): AgentRemoteUploadApproval {
        require(operationId.isNotBlank() && operationId.length <= 80)
        require(providerId.matches(Regex("[a-zA-Z0-9._-]{1,64}")))
        require(sourceSha256.matches(SHA256) && effectSha256.matches(SHA256))
        require(maxUploadBytes > 0L)
        require(ttlMillis in 1L..DEFAULT_TTL_MILLIS)
        val expiresAt = Math.addExact(nowEpochMillis, ttlMillis)
        val digest = approvalDigest(
            operationId, providerId, sourceSha256, effectSha256, maxUploadBytes, nowEpochMillis, expiresAt,
        )
        return AgentRemoteUploadApproval(
            operationId, providerId, sourceSha256, effectSha256, maxUploadBytes,
            nowEpochMillis, expiresAt, digest,
        )
    }

    fun matches(
        approval: AgentRemoteUploadApproval,
        operationId: String,
        providerId: String,
        actualUploadBytes: Long,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (approval.operationId != operationId || approval.providerId != providerId) return false
        if (approval.sourceSha256.matches(SHA256).not() || approval.effectSha256.matches(SHA256).not()) return false
        if (actualUploadBytes <= 0L || actualUploadBytes > approval.maxUploadBytes) return false
        if (nowEpochMillis < approval.approvedAtEpochMillis || nowEpochMillis >= approval.expiresAtEpochMillis) return false
        val expected = approvalDigest(
            approval.operationId,
            approval.providerId,
            approval.sourceSha256,
            approval.effectSha256,
            approval.maxUploadBytes,
            approval.approvedAtEpochMillis,
            approval.expiresAtEpochMillis,
        )
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.US_ASCII),
            approval.approvalSha256.toByteArray(Charsets.US_ASCII),
        )
    }

    private fun approvalDigest(
        operationId: String,
        providerId: String,
        sourceSha256: String,
        effectSha256: String,
        maxUploadBytes: Long,
        approvedAtEpochMillis: Long,
        expiresAtEpochMillis: Long,
    ): String = effectDigest(
        "aura-remote-upload-v1",
        operationId,
        providerId,
        sourceSha256,
        effectSha256,
        maxUploadBytes.toString(),
        approvedAtEpochMillis.toString(),
        expiresAtEpochMillis.toString(),
    )
}
