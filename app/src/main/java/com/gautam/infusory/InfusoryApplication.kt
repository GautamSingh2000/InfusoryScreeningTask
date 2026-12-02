package com.gautam.infusory

import android.app.Application
import com.google.android.filament.gltfio.Gltfio

class InfusoryApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Loads Filament's and gltfio's native (C++) libraries. Must run once, before any
        // Filament class is used, so the process-wide entry point is the right home for it.
        Gltfio.init()
    }
}
