package com.fatih.photoeditor.domain

/** Immutable undo/redo history. */
data class HistoryState<T>(
    val past: List<T> = emptyList(),
    val present: T,
    val future: List<T> = emptyList(),
) {
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    fun push(value: T): HistoryState<T> {
        if (value == present) return this
        return HistoryState((past + present).takeLast(MAX_ENTRIES), value, emptyList())
    }

    fun undo(): HistoryState<T> =
        if (!canUndo) this else HistoryState(past.dropLast(1), past.last(), listOf(present) + future)

    fun redo(): HistoryState<T> =
        if (!canRedo) this else HistoryState(past + present, future.first(), future.drop(1))

    companion object {
        const val MAX_ENTRIES = 100
    }
}
