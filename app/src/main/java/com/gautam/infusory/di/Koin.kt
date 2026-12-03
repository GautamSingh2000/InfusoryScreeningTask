package com.gautam.infusory.di

import android.app.Application
import com.gautam.infusory.core.di.coreModule
import com.gautam.infusory.features.models.di.modelsModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/**
 * The composition root: the only place that knows every DI module.
 * It sits beside core/ and features/ (not inside core/) because it depends on all of them.
 */
fun Application.initKoin() {
    startKoin {
        androidContext(this@initKoin)
        modules(coreModule, modelsModule)
    }
}
