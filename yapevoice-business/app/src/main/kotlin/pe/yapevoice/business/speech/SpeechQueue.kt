package pe.yapevoice.business.speech

import pe.yapevoice.business.data.settings.PriorityMode

/**
 * Cola de lectura. No sabe nada de Android: solo ordena los mensajes según la prioridad configurada.
 * No es segura entre hilos por sí sola; [SpeechManager] la protege con un candado.
 */
class SpeechQueue<T>(private val maxSize: Int = 30) {
    private val items = ArrayDeque<T>()

    data class AddResult<T>(
        /** Mensajes descartados por exceder el tamaño máximo (los últimos en turno). */
        val dropped: List<T>,
        /** true si el mensaje que se está leyendo debe cortarse ya. */
        val interruptCurrent: Boolean,
    )

    val size: Int get() = items.size

    fun add(item: T, mode: PriorityMode): AddResult<T> {
        when (mode) {
            PriorityMode.QUEUE -> items.addLast(item)
            PriorityMode.NEWEST_FIRST, PriorityMode.INTERRUPT -> items.addFirst(item)
        }
        val dropped = ArrayList<T>()
        while (items.size > maxSize) dropped += items.removeLast()
        return AddResult(dropped, mode == PriorityMode.INTERRUPT)
    }

    fun poll(): T? = items.removeFirstOrNull()

    /** Un mensaje cortado por otro más urgente vuelve a la cola justo detrás del que lo interrumpió. */
    fun requeueInterrupted(item: T) {
        items.add(minOf(1, items.size), item)
    }

    fun clear(): List<T> = items.toList().also { items.clear() }

    fun snapshot(): List<T> = items.toList()
}
