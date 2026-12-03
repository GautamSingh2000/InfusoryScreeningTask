package com.gautam.infusory.features.models.data.repository

import android.content.res.AssetManager
import com.gautam.infusory.core.model.DomainError
import com.gautam.infusory.core.model.Outcome
import com.gautam.infusory.core.util.mapAsset
import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.domain.repository.ModelRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads models bundled in `assets/models/`.
 *
 * The catalog is discovered from the folder, so dropping a new .glb into it is enough to make
 * it appear in the list. File bytes are memory-mapped and cached per file: the same model
 * added twice is read once. A mapped file costs no Java heap, so caching all five is cheap.
 *
 * @param ioDispatcher injected (not hard-coded) so tests can run it on a test dispatcher.
 */
class ModelRepositoryImpl(
    private val assets: AssetManager,
    private val ioDispatcher: CoroutineDispatcher,
) : ModelRepository {

    private val glbCache = ConcurrentHashMap<String, ByteBuffer>()

    override suspend fun models(): Outcome<List<ModelEntry>> = withContext(ioDispatcher) {
        try {
            val entries = assets.list(MODELS_DIR).orEmpty()
                .filter { it.endsWith(GLB_EXTENSION, ignoreCase = true) }
                .sorted()
                .map { fileName ->
                    ModelEntry(
                        id = fileName,
                        displayName = displayNameOf(fileName),
                        assetPath = "$MODELS_DIR/$fileName",
                    )
                }
            Outcome.Success(entries)
        } catch (e: IOException) {
            Outcome.Failure(DomainError.from(e, TAG))
        }
    }

    override suspend fun modelData(entry: ModelEntry): Outcome<ModelData> = withContext(ioDispatcher) {
        try {
            val mapped = glbCache.getOrPut(entry.assetPath) { assets.mapAsset(entry.assetPath) }
            // duplicate(): same bytes, independent read position, so two users of the
            // cached buffer can never disturb each other.
            Outcome.Success(ModelData(mapped.duplicate()))
        } catch (e: IOException) {
            Outcome.Failure(DomainError.from(e, TAG))
        }
    }

    /** "solar_system.glb" -> "Solar system" */
    private fun displayNameOf(fileName: String): String =
        fileName.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .replaceFirstChar { it.uppercaseChar() }

    private companion object {
        const val TAG = "ModelRepository"
        const val MODELS_DIR = "models"
        const val GLB_EXTENSION = ".glb"
    }
}
