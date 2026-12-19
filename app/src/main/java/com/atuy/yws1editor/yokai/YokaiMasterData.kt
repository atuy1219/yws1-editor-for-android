package com.atuy.yws1editor.yokai

import android.content.Context
import com.atuy.yws1editor.R

data class YokaiMasterDetail(
    val baseStats: Stat5,
    val growPattern: Stat5,
    val yokaiClass: Int,
)

data class YokaiAttitude(
    val id: Int,
    val name: String,
)

data class YokaiMasterData(
    val nameById: Map<Long, String>,
    val numberById: Map<Long, Int>,
    val detailById: Map<Long, YokaiMasterDetail>,
    val attitudes: List<YokaiAttitude>,
) {
    companion object {
        val EMPTY = YokaiMasterData(
            nameById = emptyMap(),
            numberById = emptyMap(),
            detailById = emptyMap(),
            attitudes = emptyList(),
        )
    }
}

object YokaiMasterLoader {

    private val fixedAttitudes = listOf(
        YokaiAttitude(1, "短気"),
        YokaiAttitude(2, "れいせい"),
        YokaiAttitude(3, "しんちょう"),
        YokaiAttitude(4, "やさしい"),
        YokaiAttitude(5, "いやらしい"),
        YokaiAttitude(6, "協力的"),
        YokaiAttitude(7, "荒くれ"),
        YokaiAttitude(8, "ずのう的"),
        YokaiAttitude(9, "動じない"),
        YokaiAttitude(10, "情け深い"),
        YokaiAttitude(11, "非道"),
        YokaiAttitude(12, "けんしん的"),
    )

    fun load(context: Context): YokaiMasterData {
        return runCatching {
            context.resources.openRawResource(R.raw.yokai_master_ja_jp)
                .bufferedReader(Charsets.UTF_8)
                .use { reader -> parseTsv(reader.lineSequence()) }
        }.getOrElse {
            YokaiMasterData.EMPTY
        }
    }

    internal fun parseTsv(lines: Sequence<String>): YokaiMasterData {
        val nameById = LinkedHashMap<Long, String>()
        val numberById = LinkedHashMap<Long, Int>()
        val detailById = LinkedHashMap<Long, YokaiMasterDetail>()

        lines.drop(1).forEach { line ->
            if (line.isBlank()) return@forEach
            val columns = line.split('\t')
            if (columns.size < 14) return@forEach

            val number = columns[0].toIntOrNull() ?: return@forEach
            val id = parseHexUInt32(columns[1]) ?: return@forEach
            val name = columns[2]
            val yokaiClass = columns[3].toIntOrNull() ?: return@forEach
            val hp = columns[4].toIntOrNull() ?: return@forEach
            val power = columns[5].toIntOrNull() ?: return@forEach
            val spirit = columns[6].toIntOrNull() ?: return@forEach
            val defense = columns[7].toIntOrNull() ?: return@forEach
            val speed = columns[8].toIntOrNull() ?: return@forEach
            val growHp = columns[9].toIntOrNull() ?: return@forEach
            val growPower = columns[10].toIntOrNull() ?: return@forEach
            val growSpirit = columns[11].toIntOrNull() ?: return@forEach
            val growDefense = columns[12].toIntOrNull() ?: return@forEach
            val growSpeed = columns[13].toIntOrNull() ?: return@forEach

            nameById[id] = name
            numberById[id] = number
            detailById[id] = YokaiMasterDetail(
                baseStats = Stat5(
                    hp = hp,
                    power = power,
                    spirit = spirit,
                    defense = defense,
                    speed = speed,
                ),
                growPattern = Stat5(
                    hp = growHp,
                    power = growPower,
                    spirit = growSpirit,
                    defense = growDefense,
                    speed = growSpeed,
                ),
                yokaiClass = yokaiClass,
            )
        }

        return YokaiMasterData(
            nameById = nameById,
            numberById = numberById,
            detailById = detailById,
            attitudes = fixedAttitudes,
        )
    }

    private fun parseHexUInt32(value: String): Long? {
        val normalized = value.removePrefix("0x").removePrefix("0X")
        return normalized.toLongOrNull(16)?.let { it and 0xFFFF_FFFFL }
    }
}
