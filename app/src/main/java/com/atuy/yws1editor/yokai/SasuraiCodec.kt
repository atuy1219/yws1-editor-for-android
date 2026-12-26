package com.atuy.yws1editor.yokai

data class SasuraiYokaiSummary(
    val nickname: String,
    val equipmentConfigId: Long,
    val yokaiId: Long,
    val rawSummary: ByteArray,
)

data class SasuraiEncounterOption(
    val encounterId: Long,
    val representativeYokaiId: Long,
    val representativeName: String,
    val yokaiIds: List<Long>,
    val yokaiNames: List<String>,
)

data class SasuraiResident(
    val index: Int,
    val isUsed: Boolean,
    val sequence: Int,
    val state: Int,
    val encounterId: Long,
    val displayName: String,
    val yokai: List<SasuraiYokaiSummary>,
    val statusByte: Int,
    val rawEntry: ByteArray,
)

class SasuraiCodec {
    companion object {
        const val OFFSET = 0x9610
        const val SEQUENCE_COUNTER_OFFSET = OFFSET - 4 // 0x960C (ywPassCommuData + 0x0C)
        const val ENTRY_COUNT = 9
        const val STRIDE = 0x19C
        const val REGION_SIZE = ENTRY_COUNT * STRIDE
        // appear_sasurai_npc00..08 bit indices from flag_config_0.01.cfg.bin
        const val APPEAR_FLAG_BASE_BIT = 1099

        private const val SEQUENCE_FIELD = 0x00
        private const val STATE_FIELD = 0x02
        private const val ENCOUNTER_ID_FIELD = 0x04
        private const val DISPLAY_NAME_FIELD = 0x08
        private const val DISPLAY_NAME_SIZE = 64
        private val YOKAI_FIELDS = intArrayOf(0x4c, 0xbc, 0x12c)
        private const val YOKAI_SIZE = 0x70
        private const val YOKAI_NAME_FIELD = 0x00
        private const val YOKAI_NAME_SIZE = 64
        private const val YOKAI_EQUIPMENT_FIELD = 0x40
        private const val YOKAI_ID_FIELD = 0x50
        private const val STATUS_FIELD = 0x198
    }

    fun decode(gameData: ByteArray): List<SasuraiResident> {
        SaveDataBinary.requireRange(gameData, OFFSET, REGION_SIZE, "さすらい荘領域")
        return List(ENTRY_COUNT) { index ->
            val offset = OFFSET + index * STRIDE
            val summaries = YOKAI_FIELDS.map { relative ->
                val summary = offset + relative
                SasuraiYokaiSummary(
                    nickname = readNullTerminatedUtf8(gameData, summary + YOKAI_NAME_FIELD, YOKAI_NAME_SIZE),
                    equipmentConfigId = SaveDataBinary.readUInt32Le(
                        gameData,
                        summary + YOKAI_EQUIPMENT_FIELD,
                    ),
                    yokaiId = SaveDataBinary.readUInt32Le(gameData, summary + YOKAI_ID_FIELD),
                    rawSummary = gameData.copyOfRange(summary, summary + YOKAI_SIZE),
                )
            }
            SasuraiResident(
                index = index,
                isUsed = SaveDataBinary.readUInt32Le(gameData, offset) != 0L,
                sequence = SaveDataBinary.readUInt16Le(gameData, offset + SEQUENCE_FIELD),
                state = SaveDataBinary.readUInt16Le(gameData, offset + STATE_FIELD),
                encounterId = SaveDataBinary.readUInt32Le(gameData, offset + ENCOUNTER_ID_FIELD),
                displayName = readNullTerminatedUtf8(gameData, offset + DISPLAY_NAME_FIELD, DISPLAY_NAME_SIZE),
                yokai = summaries,
                statusByte = gameData[offset + STATUS_FIELD].toInt() and 0xff,
                rawEntry = gameData.copyOfRange(offset, offset + STRIDE),
            )
        }
    }

    fun replaceResidentEntry(gameData: ByteArray, index: Int, rawEntry: ByteArray): ByteArray {
        requireResidentIndex(index)
        if (rawEntry.size != STRIDE) {
            throw java.io.IOException("さすらい荘entryサイズが不正です")
        }
        SaveDataBinary.requireRange(gameData, OFFSET, REGION_SIZE, "さすらい荘領域")
        val out = gameData.copyOf()
        rawEntry.copyInto(out, OFFSET + index * STRIDE)
        return out
    }

    /**
     * Creates a new SasuraiResident from an encounter option, optionally cloning metadata
     * from an existing resident's rawEntry.
     */
    fun createResident(
        index: Int,
        option: SasuraiEncounterOption,
        sequence: Int,
        displayName: String,
        templateRaw: ByteArray? = null,
    ): SasuraiResident {
        requireResidentIndex(index)
        val raw = if (templateRaw != null && templateRaw.size == STRIDE) {
            templateRaw.copyOf()
        } else {
            ByteArray(STRIDE)
        }
        val normalizedSeq = if (sequence in 1..0xFFFF) sequence else 1
        writeUInt16Le(raw, SEQUENCE_FIELD, normalizedSeq)
        val cleanedState = SaveDataBinary.readUInt16Le(raw, STATE_FIELD) and 0xFF7F
        writeUInt16Le(raw, STATE_FIELD, cleanedState)
        writeUInt32Le(raw, ENCOUNTER_ID_FIELD, option.encounterId)
        writeNullTerminatedUtf8(raw, DISPLAY_NAME_FIELD, DISPLAY_NAME_SIZE, displayName)
        YOKAI_FIELDS.forEachIndexed { yokaiIndex, relative ->
            val yokaiId = option.yokaiIds.getOrNull(yokaiIndex) ?: 0L
            val nickname = option.yokaiNames.getOrNull(yokaiIndex).orEmpty()
            writeNullTerminatedUtf8(raw, relative + YOKAI_NAME_FIELD, YOKAI_NAME_SIZE, nickname)
            writeUInt32Le(raw, relative + YOKAI_EQUIPMENT_FIELD, 0L)
            writeUInt32Le(raw, relative + YOKAI_ID_FIELD, yokaiId)
        }
        return decodeResident(index, raw)
    }

    /**
     * Adds a resident into an empty Wayfarer Manor slot, increments the u16 sequence counter
     * at 0x960C, and sets the corresponding appear_sasurai_npc%02d global flag bit.
     * Matches yw::ywPassCommuData::AddPassCommuData.
     */
    fun addResident(gameData: ByteArray, index: Int, rawEntry: ByteArray): ByteArray {
        requireResidentIndex(index)
        if (rawEntry.size != STRIDE) {
            throw java.io.IOException("さすらい荘entryサイズが不正です")
        }
        SaveDataBinary.requireRange(gameData, SEQUENCE_COUNTER_OFFSET, 2, "さすらい荘シーケンスカウンタ")
        SaveDataBinary.requireRange(gameData, OFFSET, REGION_SIZE, "さすらい荘領域")
        requireAppearFlagRegion(gameData)

        val slotOffset = OFFSET + index * STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, slotOffset) != 0L) {
            throw java.io.IOException("さすらい荘[$index]はすでに使用中です")
        }

        val currentCounter = SaveDataBinary.readUInt16Le(gameData, SEQUENCE_COUNTER_OFFSET)
        val nextCounter = if (((currentCounter + 1) and 0x10000) != 0) 1 else currentCounter + 1

        val out = gameData.copyOf()
        rawEntry.copyInto(out, slotOffset)
        writeUInt16Le(out, SEQUENCE_COUNTER_OFFSET, nextCounter)
        writeUInt16Le(out, slotOffset + SEQUENCE_FIELD, nextCounter)
        setAppearFlag(out, index, true)
        return out
    }

    /**
     * Deletes a resident by zero-clearing the 412-byte slot and clearing the
     * corresponding appear_sasurai_npc%02d global flag bit.
     * Matches yw::ywPassCommuData::RemovePassCommuData.
     */
    fun deleteResident(gameData: ByteArray, index: Int): ByteArray {
        requireResidentIndex(index)
        SaveDataBinary.requireRange(gameData, OFFSET, REGION_SIZE, "さすらい荘領域")
        requireAppearFlagRegion(gameData)

        val slotOffset = OFFSET + index * STRIDE
        val out = gameData.copyOf()
        out.fill(0, slotOffset, slotOffset + STRIDE)
        setAppearFlag(out, index, false)
        return out
    }

    fun readAppearFlag(gameData: ByteArray, index: Int): Boolean {
        requireResidentIndex(index)
        requireAppearFlagRegion(gameData)
        val bitIndex = APPEAR_FLAG_BASE_BIT + index
        val byteOffset = DailySystemCodec.GLOBAL_FLAG_DATA_OFFSET + (bitIndex / 8)
        val mask = 1 shl (bitIndex % 8)
        return (gameData[byteOffset].toInt() and mask) != 0
    }

    fun replaceEncounter(resident: SasuraiResident, option: SasuraiEncounterOption): SasuraiResident {
        requireResidentIndex(resident.index)
        if (!resident.isUsed) return resident
        if (resident.encounterId == option.encounterId) return resident

        val raw = resident.rawEntry.copyOf()
        writeUInt32Le(raw, ENCOUNTER_ID_FIELD, option.encounterId)
        YOKAI_FIELDS.forEachIndexed { index, relative ->
            val yokaiId = option.yokaiIds.getOrNull(index) ?: 0L
            writeUInt32Le(raw, relative + YOKAI_ID_FIELD, yokaiId)
        }

        return decodeResident(resident.index, raw)
    }

    private fun decodeResident(index: Int, rawEntry: ByteArray): SasuraiResident {
        if (rawEntry.size != STRIDE) {
            throw java.io.IOException("さすらい荘entryサイズが不正です")
        }
        val summaries = YOKAI_FIELDS.map { relative ->
            SasuraiYokaiSummary(
                nickname = readNullTerminatedUtf8(rawEntry, relative + YOKAI_NAME_FIELD, YOKAI_NAME_SIZE),
                equipmentConfigId = SaveDataBinary.readUInt32Le(rawEntry, relative + YOKAI_EQUIPMENT_FIELD),
                yokaiId = SaveDataBinary.readUInt32Le(rawEntry, relative + YOKAI_ID_FIELD),
                rawSummary = rawEntry.copyOfRange(relative, relative + YOKAI_SIZE),
            )
        }
        return SasuraiResident(
            index = index,
            isUsed = SaveDataBinary.readUInt32Le(rawEntry, 0) != 0L,
            sequence = SaveDataBinary.readUInt16Le(rawEntry, SEQUENCE_FIELD),
            state = SaveDataBinary.readUInt16Le(rawEntry, STATE_FIELD),
            encounterId = SaveDataBinary.readUInt32Le(rawEntry, ENCOUNTER_ID_FIELD),
            displayName = readNullTerminatedUtf8(rawEntry, DISPLAY_NAME_FIELD, DISPLAY_NAME_SIZE),
            yokai = summaries,
            statusByte = rawEntry[STATUS_FIELD].toInt() and 0xff,
            rawEntry = rawEntry.copyOf(),
        )
    }

    private fun readNullTerminatedUtf8(data: ByteArray, offset: Int, size: Int): String {
        SaveDataBinary.requireRange(data, offset, size, "文字列")
        var end = offset
        while (end < offset + size && data[end] != 0.toByte()) end++
        return data.copyOfRange(offset, end).toString(Charsets.UTF_8)
    }

    private fun requireResidentIndex(index: Int) {
        if (index !in 0 until ENTRY_COUNT) {
            throw java.io.IOException("さすらい荘entry indexが不正です")
        }
    }

    private fun requireAppearFlagRegion(gameData: ByteArray) {
        SaveDataBinary.requireRange(
            gameData,
            DailySystemCodec.GLOBAL_FLAG_DATA_OFFSET,
            DailySystemCodec.GLOBAL_FLAG_DATA_SIZE,
            "さすらい荘出現フラグ領域",
        )
    }

    private fun setAppearFlag(data: ByteArray, index: Int, enabled: Boolean) {
        val bitIndex = APPEAR_FLAG_BASE_BIT + index
        val byteOffset = DailySystemCodec.GLOBAL_FLAG_DATA_OFFSET + (bitIndex / 8)
        val mask = 1 shl (bitIndex % 8)
        val current = data[byteOffset].toInt() and 0xff
        data[byteOffset] = (if (enabled) current or mask else current and mask.inv()).toByte()
    }

    private fun writeNullTerminatedUtf8(data: ByteArray, offset: Int, size: Int, value: String) {
        SaveDataBinary.requireRange(data, offset, size, "文字列")
        data.fill(0, offset, offset + size)
        if (value.isEmpty() || size <= 1) return
        val maxBytes = size - 1
        var written = 0
        for (ch in value) {
            val encoded = ch.toString().toByteArray(Charsets.UTF_8)
            if (written + encoded.size > maxBytes) break
            encoded.copyInto(data, offset + written)
            written += encoded.size
        }
    }

    private fun writeUInt16Le(data: ByteArray, offset: Int, value: Int) {
        SaveDataBinary.requireRange(data, offset, 2, "u16")
        data[offset] = (value and 0xff).toByte()
        data[offset + 1] = ((value ushr 8) and 0xff).toByte()
    }

    private fun writeUInt32Le(data: ByteArray, offset: Int, value: Long) {
        SaveDataBinary.requireRange(data, offset, 4, "u32")
        repeat(4) { index ->
            data[offset + index] = ((value ushr (index * 8)) and 0xff).toByte()
        }
    }
}
