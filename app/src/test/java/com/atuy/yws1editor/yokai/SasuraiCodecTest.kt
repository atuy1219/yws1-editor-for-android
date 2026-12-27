package com.atuy.yws1editor.yokai

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SasuraiCodecTest {
    private val codec = SasuraiCodec()

    @Test
    fun decodesFirstAndNinthResidentBoundaryAndSummaries() {
        val data = fixture()
        val first = SasuraiCodec.OFFSET
        putU16(data, first, 0x1234)
        putU16(data, first + 2, 0x0081)
        putU32(data, first + 4, 0x89ABCDEF)
        "resident".toByteArray().copyInto(data, first + 8)
        putU32(data, first + 0x4c + 0x40, 0x10203040)
        putU32(data, first + 0x4c + 0x50, 0xFEDCBA98)

        val ninth = SasuraiCodec.OFFSET + (SasuraiCodec.ENTRY_COUNT - 1) * SasuraiCodec.STRIDE
        putU16(data, ninth, 9)
        putU32(data, ninth + 4, 0x55667788)
        data[ninth + 0x198] = 1

        val decoded = codec.decode(data)

        assertEquals(SasuraiCodec.ENTRY_COUNT, decoded.size)
        assertTrue(decoded.first().isUsed)
        assertEquals(0x1234, decoded.first().sequence)
        assertEquals(0x81, decoded.first().state)
        assertEquals(0x89ABCDEFL, decoded.first().encounterId)
        assertEquals("resident", decoded.first().displayName)
        assertEquals(3, decoded.first().yokai.size)
        assertEquals(0x10203040L, decoded.first().yokai.first().equipmentConfigId)
        assertEquals(0xFEDCBA98L, decoded.first().yokai.first().yokaiId)
        assertTrue(decoded.last().isUsed)
        assertEquals(1, decoded.last().statusByte)
    }

    @Test
    fun allZeroResidentIsEmpty() {
        val decoded = codec.decode(fixture())
        assertEquals(SasuraiCodec.ENTRY_COUNT, decoded.size)
        assertFalse(decoded.first().isUsed)
        assertFalse(decoded.last().isUsed)
    }

    @Test
    fun rejectsDataTruncatedBeforeNinthResidentEnd() {
        assertThrows(IOException::class.java) {
            codec.decode(ByteArray(SasuraiCodec.OFFSET + SasuraiCodec.REGION_SIZE - 1))
        }
    }

    @Test
    fun replaceEncounterUpdatesEncounterAndYokaiIdsOnly() {
        val data = fixture()
        val first = SasuraiCodec.OFFSET
        putU16(data, first, 0x1234)
        putU32(data, first + 4, 0x11111111)
        putU32(data, first + 0x4c + 0x50, 0xAAAAAAAAL)
        putU32(data, first + 0xbc + 0x50, 0xBBBBBBBBL)
        putU32(data, first + 0x12c + 0x50, 0xCCCCCCCCL)
        data[first + 0x198] = 7
        val originalResident = codec.decode(data).first()
        val option = SasuraiEncounterOption(
            encounterId = 0x22222222,
            representativeYokaiId = 0x44444444,
            representativeName = "代表",
            yokaiIds = listOf(0x33333333, 0x44444444, 0x55555555),
            yokaiNames = listOf("一体目", "代表", "三体目"),
        )

        val updatedResident = codec.replaceEncounter(originalResident, option)
        val updatedGame = codec.replaceResidentEntry(data, 0, updatedResident.rawEntry)
        val decoded = codec.decode(updatedGame).first()

        assertEquals(0x22222222L, decoded.encounterId)
        assertEquals(0x33333333L, decoded.yokai[0].yokaiId)
        assertEquals(0x44444444L, decoded.yokai[1].yokaiId)
        assertEquals(0x55555555L, decoded.yokai[2].yokaiId)
        assertEquals(0x1234, decoded.sequence)
        assertEquals(7, decoded.statusByte)

        val expected = originalResident.rawEntry.copyOf()
        putU32(expected, 0x04, 0x22222222)
        putU32(expected, 0x4c + 0x50, 0x33333333)
        putU32(expected, 0xbc + 0x50, 0x44444444)
        putU32(expected, 0x12c + 0x50, 0x55555555)
        assertArrayEquals(expected, updatedResident.rawEntry)
    }

    @Test
    fun replaceResidentEntryRejectsWrongEntrySize() {
        assertThrows(IOException::class.java) {
            codec.replaceResidentEntry(fixture(), 0, ByteArray(SasuraiCodec.STRIDE - 1))
        }
    }

    @Test
    fun addsAndDeletesResidentWithSequenceCounterAndAppearFlag() {
        val data = fixture()
        putU16(data, SasuraiCodec.SEQUENCE_COUNTER_OFFSET, 0xFFFF)
        val option = SasuraiEncounterOption(
            encounterId = 0x22222222,
            representativeYokaiId = 0x44444444,
            representativeName = "ツチノコパンダ",
            yokaiIds = listOf(0x33333333, 0x44444444, 0x55555555),
            yokaiNames = listOf("一体目", "ツチノコパンダ", "三体目"),
        )
        val created = codec.createResident(
            index = 2,
            option = option,
            sequence = 1,
            displayName = "さすらい人",
        )

        val added = codec.addResident(data, index = 2, rawEntry = created.rawEntry)
        val decoded = codec.decode(added)

        assertTrue(decoded[2].isUsed)
        // 0xFFFF wraps to 1 matching ywPassCommuData::AddPassCommuData
        assertEquals(1, SaveDataBinary.readUInt16Le(added, SasuraiCodec.SEQUENCE_COUNTER_OFFSET))
        assertEquals(1, decoded[2].sequence)
        assertEquals(0x22222222L, decoded[2].encounterId)
        assertEquals("さすらい人", decoded[2].displayName)
        assertEquals(0x44444444L, decoded[2].yokai[1].yokaiId)
        assertTrue(codec.readAppearFlag(added, 2))
        assertFalse(codec.readAppearFlag(added, 0))

        // Verify exact global flag bit 1099 + 2 = 1101 -> byte 0xF4 + 137 = 0x17D, bit 5
        val expectedByteOffset = DailySystemCodec.GLOBAL_FLAG_DATA_OFFSET + ((SasuraiCodec.APPEAR_FLAG_BASE_BIT + 2) / 8)
        val expectedMask = 1 shl ((SasuraiCodec.APPEAR_FLAG_BASE_BIT + 2) % 8)
        assertTrue((added[expectedByteOffset].toInt() and expectedMask) != 0)

        assertThrows(IOException::class.java) {
            codec.addResident(added, index = 2, rawEntry = created.rawEntry)
        }

        val deleted = codec.deleteResident(added, index = 2)
        val afterDelete = codec.decode(deleted)
        assertFalse(afterDelete[2].isUsed)
        assertEquals(0, afterDelete[2].sequence)
        assertFalse(codec.readAppearFlag(deleted, 2))
    }

    private fun fixture() = ByteArray(SasuraiCodec.OFFSET + SasuraiCodec.REGION_SIZE)

    private fun putU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = value.toByte()
        data[offset + 1] = (value ushr 8).toByte()
    }

    private fun putU32(data: ByteArray, offset: Int, value: Long) {
        repeat(4) { index -> data[offset + index] = (value ushr (index * 8)).toByte() }
    }
}
