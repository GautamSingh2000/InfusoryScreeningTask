package com.gautam.infusory.features.models.data.local

import com.gautam.infusory.features.models.domain.model.ModelPartLabel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reads the part labels out of a .glb file.
 *
 * A .glb is a small binary container:
 * ```
 * offset 0   "glTF"            magic, 4 bytes
 * offset 4   2                 version
 * offset 8   total length
 * offset 12  JSON chunk length
 * offset 16  "JSON"            chunk type
 * offset 20  the JSON text     <- what we read
 * ...        BIN chunk         (meshes, textures: not needed for labels)
 * ```
 * All numbers are 32-bit little-endian. In the JSON, the `nodes` array lists every part;
 * a node with `extras.prop` is labelled:
 * `{ "name": "Empty.004", "translation": [...], "extras": { "prop": "Eyepiece" } }`
 *
 * Pure Kotlin (no Android): unit-tested in `GlbLabelParserTest`.
 */
internal object GlbLabelParser {

    private const val GLB_MAGIC = 0x46546C67 // "glTF" read as a little-endian int
    private const val JSON_CHUNK_TYPE = 0x4E4F534A // "JSON" read as a little-endian int
    private const val HEADER_SIZE = 12
    private const val CHUNK_HEADER_SIZE = 8

    /**
     * @return the labels in file order; empty if the model has none.
     * @throws IllegalArgumentException if [glb] is not a valid glTF binary or its JSON is broken
     * (kotlinx' SerializationException is an IllegalArgumentException too).
     */
    fun parse(glb: ByteBuffer): List<ModelPartLabel> {
        // duplicate(): read with our own position and byte order; the caller's buffer, which
        // may be shared through the cache, is never touched.
        val buffer = glb.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        require(buffer.limit() >= HEADER_SIZE + CHUNK_HEADER_SIZE) { "File too small to be a .glb" }
        require(buffer.getInt(0) == GLB_MAGIC) { "Not a .glb file (bad magic)" }

        val jsonLength = buffer.getInt(HEADER_SIZE)
        require(buffer.getInt(HEADER_SIZE + 4) == JSON_CHUNK_TYPE) { "First chunk is not JSON" }
        val jsonStart = HEADER_SIZE + CHUNK_HEADER_SIZE
        require(jsonLength > 0 && jsonStart + jsonLength <= buffer.limit()) { "Bad JSON chunk length" }

        val jsonBytes = ByteArray(jsonLength)
        buffer.position(jsonStart)
        buffer.get(jsonBytes)
        return labelsFromJson(jsonBytes.decodeToString())
    }

    /** Separate from [parse] so the JSON rules can be tested without building a binary file. */
    fun labelsFromJson(json: String): List<ModelPartLabel> {
        val root = Json.parseToJsonElement(json) as? JsonObject ?: return emptyList()
        val nodes = root["nodes"] as? JsonArray ?: return emptyList()
        return nodes.mapNotNull { node ->
            // "as?" everywhere: a file with an unexpected shape (extras as a string, prop as a
            // number...) just has no label on that node; it never crashes the app.
            val obj = node as? JsonObject ?: return@mapNotNull null
            val name = (obj["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val extras = obj["extras"] as? JsonObject
            // JsonNull is a JsonPrimitive whose content is the word "null": skip it explicitly.
            val text = (extras?.get("prop") as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()
            // A label needs both: a name to find the node in the 3D asset, and some text.
            if (name.isNullOrEmpty() || text.isNullOrEmpty()) null else ModelPartLabel(name, text)
        }
    }
}
