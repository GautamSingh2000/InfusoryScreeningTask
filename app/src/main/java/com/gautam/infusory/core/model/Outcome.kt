package com.gautam.infusory.core.model

/**
 * The result of a one-shot operation: it either worked ([Success]) or failed with a typed
 * reason ([Failure]). There is deliberately no `Loading` case: loading belongs to the screen's
 * UiState, not to a result.
 */
sealed interface Outcome<out T> {
    data class Success<out T>(val value: T) : Outcome<T>
    data class Failure(val error: DomainError) : Outcome<Nothing>
}
