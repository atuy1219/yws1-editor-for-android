package com.atuy.yws1editor.yokai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class MasterDataLoaderTest {

    private fun rawFile(name: String): File {
        val candidates = listOf(
            File("src/main/res/raw/$name"),
            File("app/src/main/res/raw/$name"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Raw resource file not found: $name (cwd=${File(".").absolutePath})")
    }

    @Test
    fun parseYokaiMasterTsvLoadsAll245MedalliumEntries() {
        val data = rawFile("yokai_master_ja_jp.tsv").useLines { lines ->
            YokaiMasterLoader.parseTsv(lines)
        }

        assertEquals(245, data.nameById.size)
        assertEquals(245, data.numberById.size)
        assertEquals(245, data.detailById.size)
        assertEquals(12, data.attitudes.size)

        val buyoujinbouId = 0xAD283FB7L
        assertEquals("ぶようじん坊", data.nameById[buyoujinbouId])
        assertEquals(1, data.numberById[buyoujinbouId])
        val buyoujinbouDetail = data.detailById[buyoujinbouId]
        assertNotNull(buyoujinbouDetail)
        assertEquals(Stat5(29, 27, 19, 17, 26), buyoujinbouDetail!!.baseStats)
        assertEquals(Stat5(2, 2, 3, 0, 0), buyoujinbouDetail.growPattern)
        assertEquals(1, buyoujinbouDetail.yokaiClass)

        val komejiiId = 0x442FF647L
        assertEquals("こめ爺", data.nameById[komejiiId])
        assertEquals(118, data.numberById[komejiiId])
    }

    @Test
    fun parseItemNamesTsvLoadsAllCategories() {
        val parsed = rawFile("item_names_ja_jp.tsv").useLines { lines ->
            SaveDomainMasterLoader.parseItemNamesTsv(lines)
        }

        assertEquals(192, parsed.itemNames.size)
        assertEquals(60, parsed.equipmentNames.size)
        assertEquals(129, parsed.keyItemNames.size)
        assertEquals("うめおにぎり", parsed.itemNames[0x6B85C07AL])
        assertEquals("ミンミンゼミ", parsed.itemNames[0xD03E27FEL])
        assertEquals("そまつなうでわ", parsed.equipmentNames[0x4511AA26L])
        assertEquals("妖怪ウォッチ", parsed.keyItemNames[0x4F6B8097L])
    }
}
