package ovh.verbois.shokzfiller.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * Releases work strictly by position, so a slow early item never lets a later one jump ahead:
 * MP3 mode plays in transmission order. A position given up with [done] lets the next one through.
 */
class OrderGate(first: Int) {
    private data class State(val next: Int, val done: Set<Int> = emptySet())

    private val state = MutableStateFlow(State(first))

    suspend fun await(position: Int) {
        state.first { position <= it.next }
    }

    fun done(position: Int) {
        state.update { current ->
            if (position < current.next) return@update current
            val done = current.done + position
            var next = current.next
            while (next in done) next++
            State(next, done.filterTo(HashSet()) { it >= next })
        }
    }
}
