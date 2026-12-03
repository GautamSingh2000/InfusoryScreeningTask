package com.gautam.infusory.core.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus

/**
 * Every ViewModel extends this. [scope] is `viewModelScope` plus an exception handler:
 * an unexpected exception in a launched coroutine is logged instead of crashing the app.
 */
abstract class BaseViewModel : ViewModel() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(this::class.simpleName, "Unhandled coroutine exception", throwable)
    }

    protected val scope: CoroutineScope = viewModelScope + exceptionHandler
}
