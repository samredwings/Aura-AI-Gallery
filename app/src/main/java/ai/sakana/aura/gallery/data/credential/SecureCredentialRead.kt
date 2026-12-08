package ai.sakana.aura.gallery.data.credential

/**
 * Keeps an absent credential distinct from a credential that Android Keystore could not read.
 * The failure message is deliberately generic and never includes stored values or exception text.
 */
internal sealed interface SecureCredentialRead<out T> {
    data class Value<T>(val value: T) : SecureCredentialRead<T>
    data class Unreadable(val message: String = ERROR_MESSAGE) : SecureCredentialRead<Nothing>

    companion object {
        const val ERROR_MESSAGE =
            "Android secure storage could not be read. Retry secure storage or re-enter the credential."

        fun <T> capture(read: () -> T): SecureCredentialRead<T> = try {
            Value(read())
        } catch (_: Exception) {
            Unreadable()
        }
    }
}
