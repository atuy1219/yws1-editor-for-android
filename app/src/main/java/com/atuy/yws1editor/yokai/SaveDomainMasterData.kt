package com.atuy.yws1editor.yokai

import android.content.Context
import com.atuy.yws1editor.R

data class SaveDomainMasterData(
    val itemNames: Map<Long, String>,
    val equipmentNames: Map<Long, String>,
    val keyItemNames: Map<Long, String>,
    val sasuraiEncounterOptions: List<SasuraiEncounterOption>,
    val gashaPrizeEntries: List<GashaPrizeEntry>,
) {
    companion object {
        val EMPTY = SaveDomainMasterData(emptyMap(), emptyMap(), emptyMap(), emptyList(), emptyList())
    }
}

internal data class ParsedItemNames(
    val itemNames: Map<Long, String>,
    val equipmentNames: Map<Long, String>,
    val keyItemNames: Map<Long, String>,
)

object SaveDomainMasterLoader {

    fun load(context: Context): SaveDomainMasterData {
        val parsedItems = context.resources.openRawResource(R.raw.item_names_ja_jp)
            .bufferedReader(Charsets.UTF_8)
            .use { reader -> parseItemNamesTsv(reader.lineSequence()) }
        return SaveDomainMasterData(
            itemNames = parsedItems.itemNames,
            equipmentNames = parsedItems.equipmentNames,
            keyItemNames = parsedItems.keyItemNames,
            sasuraiEncounterOptions = loadSasuraiEncounters(context),
            gashaPrizeEntries = loadGashaPrizeTable(context),
        )
    }

    internal fun parseItemNamesTsv(lines: Sequence<String>): ParsedItemNames {
        val itemNames = LinkedHashMap<Long, String>()
        val equipmentNames = LinkedHashMap<Long, String>()
        val keyItemNames = LinkedHashMap<Long, String>()

        lines.drop(1).forEach { line ->
            if (line.isBlank()) return@forEach
            val columns = line.split('\t')
            if (columns.size < 3) return@forEach
            val category = columns[0]
            val id = parseHexUInt32(columns[1]) ?: return@forEach
            val name = columns[2]
            when (category) {
                "consume", "creature" -> itemNames[id] = name
                "equipment" -> equipmentNames[id] = name
                "important" -> keyItemNames[id] = name
            }
        }

        return ParsedItemNames(
            itemNames = itemNames,
            equipmentNames = equipmentNames,
            keyItemNames = keyItemNames,
        )
    }

    private fun loadSasuraiEncounters(context: Context): List<SasuraiEncounterOption> {
        val lines = context.resources.openRawResource(R.raw.sasurai_encounter_ja_jp)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readLines() }
        return lines.drop(1).mapNotNull { line ->
            val columns = line.split('\t')
            if (columns.size < 9) return@mapNotNull null
            val encounterId = parseHexUInt32(columns[0]) ?: return@mapNotNull null
            val representativeYokaiId = parseHexUInt32(columns[1]) ?: return@mapNotNull null
            val yokaiIds = listOf(columns[3], columns[5], columns[7]).map { value ->
                parseHexUInt32(value) ?: 0L
            }
            SasuraiEncounterOption(
                encounterId = encounterId,
                representativeYokaiId = representativeYokaiId,
                representativeName = columns[2],
                yokaiIds = yokaiIds,
                yokaiNames = listOf(columns[4], columns[6], columns[8]),
            )
        }
    }

    private fun parseHexUInt32(value: String): Long? {
        val normalized = value.removePrefix("0x").removePrefix("0X")
        return normalized.toLongOrNull(16)?.let { it and 0xFFFF_FFFFL }
    }

    private fun loadGashaPrizeTable(context: Context): List<GashaPrizeEntry> {
        val lines = context.resources.openRawResource(R.raw.gasha_prize_table)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readLines() }
        return lines.drop(1).mapNotNull { line ->
            val columns = line.split('\t')
            if (columns.size < 14) return@mapNotNull null
            val slot = columns[0].toIntOrNull() ?: return@mapNotNull null
            val rateListKey = parseHexUInt32(columns[1]) ?: return@mapNotNull null
            val rangeStart = columns[2].toIntOrNull() ?: return@mapNotNull null
            val rangeEndExclusive = columns[3].toIntOrNull() ?: return@mapNotNull null
            val configKey = parseHexUInt32(columns[4]) ?: return@mapNotNull null
            val prizeId = parseHexUInt32(columns[6]) ?: return@mapNotNull null
            val classWeights = listOf(columns[9], columns[10], columns[11], columns[12], columns[13]).map { value ->
                value.toIntOrNull() ?: 0
            }
            GashaPrizeEntry(
                slot = slot,
                rateListKey = rateListKey,
                rangeStart = rangeStart,
                rangeEndExclusive = rangeEndExclusive,
                configKey = configKey,
                prizeKind = columns[5],
                prizeId = prizeId,
                identifier = columns[7],
                name = columns[8],
                classWeights = classWeights,
            )
        }
    }
}
