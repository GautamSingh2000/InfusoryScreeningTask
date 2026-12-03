package com.gautam.infusory.core.model

import android.util.Log
import java.io.FileNotFoundException
import java.io.IOException

/** Every failure the app can report, as a closed set the UI can map to a message. */
sealed interface DomainError {

    /** The requested file does not exist. */
    data object NotFound : DomainError

    /** The file exists but could not be read. */
    data object Storage : DomainError

    /** The file was read but its content is not usable (e.g. a corrupt .glb). */
    data object InvalidData : DomainError

    data class Unknown(val cause: Throwable) : DomainError

    companion object {
        /** Logs the cause first, then classifies it, so no failure is ever silently swallowed. */
        fun from(throwable: Throwable, tag: String): DomainError {
            Log.e(tag, "Operation failed", throwable)
            return when (throwable) {
                is FileNotFoundException -> NotFound
                is IOException -> Storage
                is IllegalArgumentException -> InvalidData
                else -> Unknown(throwable)
            }
        }
    }
}
