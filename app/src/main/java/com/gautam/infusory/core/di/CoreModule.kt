package com.gautam.infusory.core.di

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** Core's own singletons. Feature singletons live in each feature's module. */
val coreModule = module {
    single { androidContext().assets }
}
