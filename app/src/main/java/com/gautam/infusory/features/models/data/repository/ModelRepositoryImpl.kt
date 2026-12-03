package com.gautam.infusory.features.models.data.repository

import android.content.res.AssetManager
import com.gautam.infusory.core.model.DomainError
import com.gautam.infusory.core.model.Outcome
import com.gautam.infusory.core.util.mapAsset
import com.gautam.infusory.features.models.data.local.GlbLabelParser
import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.domain.repository.ModelRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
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

    /** Per file: the mapped bytes AND the parsed labels, so neither is redone on a re-add. */
    private val cache = ConcurrentHashMap<String, ModelData>()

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
            val cached = cache.getOrPut(entry.assetPath) {
                val mapped = assets.mapAsset(entry.assetPath)
                // Parsed once per file, here on the IO thread: the JSON of the microscope
                // alone is ~110 KB, not something to parse on the main thread.
                ModelData(mapped, GlbLabelParser.parse(mapped))
            }
            // duplicate(): same bytes, independent read position, so two users of the
            // cached buffer can never disturb each other. Labels are immutable: shared as is.
            Outcome.Success(ModelData(cached.glb.duplicate(), cached.labels))
        } catch (e: IOException) {
            Outcome.Failure(DomainError.from(e, TAG))
        } catch (e: IllegalArgumentException) {
            // Not a valid .glb (bad header or broken JSON): Filament could not load it either.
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
