package com.gautam.infusory.features.models.data.local

import com.gautam.infusory.features.models.domain.model.ModelPartLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlbLabelParserTest {

    @Test
    fun `reads extras prop of labelled nodes, in file order`() {
        val json = """
            {"asset":{"version":"2.0"},"nodes":[
              {"name":"Empty.004","translation":[0,1,0],"extras":{"prop":"Eyepiece"}},
              {"name":"Mesh.001","mesh":0},
              {"name":"Empty.001","extras":{"prop":"Body Tube"}}
            ]}
        """.trimIndent()
        assertEquals(
            listOf(ModelPartLabel("Empty.004", "Eyepiece"), ModelPartLabel("Empty.001", "Body Tube")),
            GlbLabelParser.parse(glbOf(json)),
        )
    }

    @Test
    fun `skips nodes without a name or without usable text`() {
        val json = """
            {"nodes":[
              {"extras":{"prop":"No name"}},
              {"name":"A","extras":{"uuid":"53cb"}},
              {"name":"B","extras":{"prop":"   "}},
              {"name":"C","extras":{"prop":null}},
              {"name":"D","extras":"not an object"},
              {"name":"E","extras":{"prop":"  Saturn  "}}
            ]}
        """.trimIndent()
        assertEquals(listOf(ModelPartLabel("E", "Saturn")), GlbLabelParser.labelsFromJson(json))
    }

    @Test
    fun `a model without nodes has no labels`() {
        assertTrue(GlbLabelParser.labelsFromJson("""{"asset":{"version":"2.0"}}""").isEmpty())
    }

    @Test
    fun `does not move the caller's buffer`() {
        val glb = glbOf("""{"nodes":[]}""")
        GlbLabelParser.parse(glb)
        assertEquals(0, glb.position())
    }

    @Test
    fun `rejects a file that is not a glb`() {
        val notGlb = ByteBuffer.wrap("this is definitely not a glb file".toByteArray())
        assertThrows(IllegalArgumentException::class.java) { GlbLabelParser.parse(notGlb) }
    }

    @Test
    fun `rejects a json chunk longer than the file`() {
        val glb = glbOf("""{"nodes":[]}""")
        glb.order(ByteOrder.LITTLE_ENDIAN).putInt(12, 10_000) // lie about the chunk length
        assertThrows(IllegalArgumentException::class.java) { GlbLabelParser.parse(glb) }
    }

    @Test
    fun `rejects broken json`() {
        assertThrows(IllegalArgumentException::class.java) { GlbLabelParser.parse(glbOf("""{"nodes":[""")) }
    }

    /** A minimal .glb: 12-byte header + one JSON chunk (padded to 4 bytes, as the spec asks). */
    private fun glbOf(json: String): ByteBuffer {
        val jsonBytes = json.toByteArray()
        val padded = (jsonBytes.size + 3) / 4 * 4
        val total = 12 + 8 + padded
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67) // "glTF"
            putInt(2) // version
            putInt(total)
            putInt(padded) // JSON chunk length
            putInt(0x4E4F534A) // "JSON"
            put(jsonBytes)
            repeat(padded - jsonBytes.size) { put(' '.code.toByte()) }
            rewind()
        }
    }
}
