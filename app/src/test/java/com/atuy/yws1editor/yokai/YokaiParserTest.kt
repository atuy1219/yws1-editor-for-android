package com.atuy.yws1editor.yokai

import org.junit.Assert.assertEquals
import org.junit.Test

class YokaiParserTest {
    private val parser = YokaiParser()
    private val yokaiStart = 0x1D40
    private val recordSize = 0x7C

    @Test
    fun parseTreatsIvaAndCbAsSignedBytesAndIvbAsUnsignedNibbles() {
        val data = newRecord()
        writeBytes(data, yokaiStart + 0x60, listOf(-128, -1, 0, 1, 127))
        writeBytes(data, yokaiStart + 0x65, listOf(0xF0, 0xE1, 0xD2, 0xC3, 0xB4))
        writeBytes(data, yokaiStart + 0x6A, listOf(127, 1, 0, -1, -128))

        val entry = parser.parse(data).single()

        assertEquals(Stat5(-128, -1, 0, 1, 127), entry.iva)
        assertEquals(Stat5(0, 1, 2, 3, 4), entry.ivb1)
        assertEquals(Stat5(15, 14, 13, 12, 11), entry.ivb2)
        assertEquals(Stat5(127, 1, 0, -1, -128), entry.cb)
    }

    @Test
    fun applyEntriesClampsSignedBytesAndPacksUnsignedNibbles() {
        val data = newRecord()
        val original = parser.parse(data).single()
        val edited = original.copy(
            iva = Stat5(-129, -128, -1, 127, 128),
            ivb1 = Stat5(-1, 0, 1, 15, 16),
            ivb2 = Stat5(16, 15, 14, 0, -1),
            cb = Stat5(128, 127, 1, -128, -129),
        )

        val reparsed = parser.parse(parser.applyEntries(data, listOf(edited))).single()

        assertEquals(Stat5(-128, -128, -1, 127, 127), reparsed.iva)
        assertEquals(Stat5(0, 0, 1, 15, 15), reparsed.ivb1)
        assertEquals(Stat5(15, 15, 14, 0, 0), reparsed.ivb2)
        assertEquals(Stat5(127, 127, 1, -128, -128), reparsed.cb)
    }

    @Test
    fun applyEntriesInitializesNewYokaiSlotAndZeroClearsDeletedSlot() {
        val data = ByteArray(yokaiStart + recordSize * 2)
        writeIntLe(data, yokaiStart, 0x00010000)
        writeIntLe(data, yokaiStart + 0x04, 0x11111111)
        writeIntLe(data, yokaiStart + 0x48, 0x00021000)

        val existing = parser.parse(data).single()
        assertEquals(0x00021000L, existing.equipHandle)

        val newHandle = YokaiParser.allocateHandle(listOf(existing), slot = 1)
        assertEquals(0x00020001L, newHandle)

        val added = YokaiEntry(
            slot = 1,
            handle = newHandle,
            id = 0x22222222L,
            name = "テスト妖怪",
            level = 25,
            attackLevel = 1,
            techniqueLevel = 1,
            soultimateLevel = 1,
            attitudeId = 1,
            majimeCorrection = 0,
            stateFlags = 0,
            iva = Stat5(0, 0, 0, 0, 0),
            ivb1 = Stat5(2, 2, 2, 2, 2),
            ivb2 = Stat5(0, 0, 0, 0, 0),
            cb = Stat5(0, 0, 0, 0, 0),
        )

        // Delete slot 0 and add slot 1
        val updated = parser.applyEntries(data, listOf(added))
        val reparsed = parser.parse(updated)
        assertEquals(1, reparsed.size)
        assertEquals(1, reparsed.single().slot)
        assertEquals(newHandle, reparsed.single().handle)
        assertEquals(0x22222222L, reparsed.single().id)
        assertEquals(25, reparsed.single().level)
        // Slot 0 should be completely zero-cleared
        for (i in 0 until recordSize) {
            assertEquals(0, updated[yokaiStart + i].toInt())
        }
    }

    private fun newRecord(): ByteArray {
        val data = ByteArray(yokaiStart + recordSize)
        writeIntLe(data, yokaiStart, 1)
        writeIntLe(data, yokaiStart + 0x04, 1)
        return data
    }

    private fun writeBytes(data: ByteArray, offset: Int, values: List<Int>) {
        values.forEachIndexed { index, value -> data[offset + index] = value.toByte() }
    }

    private fun writeIntLe(data: ByteArray, offset: Int, value: Int) {
        data[offset] = value.toByte()
        data[offset + 1] = (value ushr 8).toByte()
        data[offset + 2] = (value ushr 16).toByte()
        data[offset + 3] = (value ushr 24).toByte()
    }
}
