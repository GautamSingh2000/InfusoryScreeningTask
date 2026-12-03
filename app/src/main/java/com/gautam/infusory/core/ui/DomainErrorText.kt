package com.gautam.infusory.core.ui

import androidx.annotation.StringRes
import com.gautam.infusory.R
import com.gautam.infusory.core.model.DomainError

/** The user-facing message for each [DomainError]. One mapping, used by every screen. */
@StringRes
fun DomainError.messageRes(): Int = when (this) {
    DomainError.NotFound -> R.string.error_not_found
    DomainError.Storage -> R.string.error_storage
    DomainError.InvalidData -> R.string.error_invalid_data
    is DomainError.Unknown -> R.string.error_unknown
}
