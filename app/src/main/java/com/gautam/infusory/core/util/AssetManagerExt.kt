package com.gautam.infusory.core.util

import android.content.res.AssetManager
import androidx.annotation.WorkerThread
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Memory-maps an asset instead of copying it into a Java `byte[]`.
 *
 * The OS pages the file in on demand and nothing lands on the Java heap, which matters on
 * low-RAM devices where multi-megabyte arrays trigger garbage collection. Requires the asset
 * to be stored uncompressed in the APK (`noCompress += "glb"` in app/build.gradle.kts);
 * otherwise [AssetManager.openFd] throws.
 *
 * The returned buffer stays valid after the file channel is closed.
 */
@WorkerThread
fun AssetManager.mapAsset(path: String): ByteBuffer =
    openFd(path).use { fd ->
        FileInputStream(fd.fileDescriptor).channel.use { channel ->
            channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        }
    }
