package com.atuy.yws1editor.yokai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YokaiStatRulesTest {
    @Test
    fun ivaCellMaximumMatchesOneAndTwoStatClasses() {
        assertEquals(0, YokaiStatRules.ivaCellMax(0))
        assertEquals(8, YokaiStatRules.ivaCellMax(1))
        assertEquals(8, YokaiStatRules.ivaCellMax(4))
        assertEquals(4, YokaiStatRules.ivaCellMax(5))
        assertEquals(4, YokaiStatRules.ivaCellMax(6))
        assertEquals(4, YokaiStatRules.ivaCellMax(7))
        assertEquals(8, YokaiStatRules.ivaCellMax(8))
    }

    @Test
    fun normalizeIvaMasksNonClassStatsAndCapsTwoStatClassesAtFour() {
        val normalized = YokaiStatRules.normalizeIva(
            Stat5(hp = 9, power = 9, spirit = 9, defense = 9, speed = 9),
            yokaiClass = 5,
        )

        assertEquals(Stat5(0, 0, 4, 4, 0), normalized)
        assertEquals(8, normalized.values().sum())
    }

    @Test
    fun ivb1CellMaximumMatchesElfInitParamBonusLimits() {
        assertEquals(listOf(9, 8, 7, 6, 5), YokaiStatRules.IVB1_CELL_MAX_BY_STAT)
        assertEquals(9, YokaiStatRules.ivb1CellMax(0))
        assertEquals(8, YokaiStatRules.ivb1CellMax(1))
        assertEquals(7, YokaiStatRules.ivb1CellMax(2))
        assertEquals(6, YokaiStatRules.ivb1CellMax(3))
        assertEquals(5, YokaiStatRules.ivb1CellMax(4))
    }

    @Test
    fun normalizeIvb1AlwaysProducesNaturalRangeAndExactTotal() {
        val normalized = YokaiStatRules.normalizeIvb1(Stat5(15, -3, 1, 1, 1))

        assertEquals(10, normalized.values().sum())
        assertTrue(
            normalized.values().withIndex().all { (index, value) ->
                value in 0..YokaiStatRules.ivb1CellMax(index)
            },
        )
    }

    @Test
    fun updateIvb1KeepsRequestedCellUpToPerStatMaxAndRebalancesOtherCells() {
        val updatedHp = YokaiStatRules.updateIvb1(Stat5(2, 2, 2, 2, 2), index = 0, requested = 10)
        assertEquals(9, updatedHp.hp)
        assertEquals(10, updatedHp.values().sum())

        val updatedPower = YokaiStatRules.updateIvb1(Stat5(2, 2, 2, 2, 2), index = 1, requested = 8)
        assertEquals(8, updatedPower.power)
        assertEquals(10, updatedPower.values().sum())

        val updatedSpeed = YokaiStatRules.updateIvb1(Stat5(2, 2, 2, 2, 2), index = 4, requested = 9)
        assertEquals(5, updatedSpeed.speed)
        assertEquals(10, updatedSpeed.values().sum())
    }

    @Test
    fun updateIvb1CanLowerRequestedCellWithoutBreakingTotal() {
        val updated = YokaiStatRules.updateIvb1(Stat5(9, 1, 0, 0, 0), index = 0, requested = 0)

        assertEquals(0, updated.hp)
        assertEquals(10, updated.values().sum())
        assertTrue(
            updated.values().withIndex().all { (index, value) ->
                value in 0..YokaiStatRules.ivb1CellMax(index)
            },
        )
    }
}
