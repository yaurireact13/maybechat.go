package pe.yapevoice.business.parser

/**
 * CharSequence que aborta si el motor de expresiones regulares tarda demasiado
 * (protege frente a patrones propios con retroceso catastrófico).
 */
class TimeLimitedCharSequence(
    private val inner: CharSequence,
    timeoutMs: Long = 150,
) : CharSequence {
    private val deadline = System.nanoTime() + timeoutMs * 1_000_000
    private var calls = 0

    class RegexTimeoutException : RuntimeException("La expresión regular tardó demasiado")

    override val length: Int get() = inner.length

    override fun get(index: Int): Char {
        if ((++calls and 0x3FF) == 0 && System.nanoTime() > deadline) throw RegexTimeoutException()
        return inner[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
        TimeLimitedCharSequence(inner.subSequence(startIndex, endIndex), 150)

    override fun toString(): String = inner.toString()
}
