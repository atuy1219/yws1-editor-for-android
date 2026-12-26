package com.atuy.yws1editor.yokai

import java.nio.charset.Charset

class YokaiParser(
    private val masterData: YokaiMasterData = YokaiMasterData.EMPTY,
) {
    companion object {
        const val YOKAI_START = 0x1D40
        const val YOKAI_SIZE = 0x7C
        const val MAX_YOKAI = 240
        const val STATE_FLAG_PT_LOCK = 0x01

        /**
         * Matches yw::util::GENERIC_HANDLE<u32, 12, 4, 16> for player yokai (category = 0).
         */
        fun allocateHandle(entries: List<YokaiEntry>, slot: Int): Long {
            val usedHandles = entries.map { it.handle }.toSet()
            val maxSerial = usedHandles.maxOfOrNull { ((it ushr 16) and 0xFFFFL).toInt() } ?: 0
            var serial = if (maxSerial in 1 until 0xFFFF) maxSerial + 1 else 1
            repeat(0xFFFF) {
                val candidate = InventoryCodec.buildHandle(0, slot, serial)
                if (candidate != 0L && candidate !in usedHandles) {
                    return candidate
                }
                serial = if (serial >= 0xFFFF) 1 else serial + 1
            }
            return InventoryCodec.buildHandle(0, slot, 1)
        }
    }

    private val yokaiStart = YOKAI_START
    private val yokaiSize = YOKAI_SIZE
    private val maxYokai = MAX_YOKAI

    fun parse(game0Data: ByteArray): List<YokaiEntry> {
        val result = mutableListOf<YokaiEntry>()

        for (i in 0 until maxYokai) {
            val base = yokaiStart + i * yokaiSize
            if (base + yokaiSize > game0Data.size) break

            val handle = readIntLe(game0Data, base).toLong() and 0xFFFFFFFFL
            val yokaiId = readIntLe(game0Data, base + 0x04).toLong() and 0xFFFFFFFFL
            if (yokaiId == 0L || yokaiId == 0xFFFFFFFFL) continue

            val rawName = game0Data.copyOfRange(base + 0x08, base + 0x08 + 36)
            val end = rawName.indexOf(0).let { if (it < 0) rawName.size else it }
            val name = rawName.copyOfRange(0, end).toString(Charset.forName("UTF-8"))

            val equipHandle = readIntLe(game0Data, base + 0x48).toLong() and 0xFFFFFFFFL
            val level = game0Data[base + 0x74].toInt() and 0xFF
            val attackLevel = game0Data[base + 0x4E].toInt() and 0xFF
            val techniqueLevel = game0Data[base + 0x52].toInt() and 0xFF
            val soultimateLevel = game0Data[base + 0x56].toInt() and 0xFF
            val attitudeId = game0Data[base + 0x75].toInt() and 0xFF
            val majimeCorrection = game0Data[base + 0x76].toInt() and 0xFF
            val stateFlags = game0Data[base + 0x77].toInt() and 0xFF

            // CalcParamBase reads IVA with LDRSB, so Byte.toInt() must sign-extend it.
            val iva = Stat5(
                hp = game0Data[base + 0x60].toInt(),
                power = game0Data[base + 0x61].toInt(),
                spirit = game0Data[base + 0x62].toInt(),
                defense = game0Data[base + 0x63].toInt(),
                speed = game0Data[base + 0x64].toInt(),
            )

            // GetPrmRandom/GetPrmEvolve and CalcParamBase split these bytes into
            // unsigned low/high nibbles. Both IVB groups therefore remain in 0..15.
            val ivb = intArrayOf(
                game0Data[base + 0x65].toInt() and 0xFF,
                game0Data[base + 0x66].toInt() and 0xFF,
                game0Data[base + 0x67].toInt() and 0xFF,
                game0Data[base + 0x68].toInt() and 0xFF,
                game0Data[base + 0x69].toInt() and 0xFF,
            )

            val ivb1 = Stat5(
                hp = ivb[0] and 0x0F,
                power = ivb[1] and 0x0F,
                spirit = ivb[2] and 0x0F,
                defense = ivb[3] and 0x0F,
                speed = ivb[4] and 0x0F,
            )
            val ivb2 = Stat5(
                hp = (ivb[0] ushr 4) and 0x0F,
                power = (ivb[1] ushr 4) and 0x0F,
                spirit = (ivb[2] ushr 4) and 0x0F,
                defense = (ivb[3] ushr 4) and 0x0F,
                speed = (ivb[4] ushr 4) and 0x0F,
            )

            // CalcParamBase reads CB with LDRSB as well.
            val cb = Stat5(
                hp = game0Data[base + 0x6A].toInt(),
                power = game0Data[base + 0x6B].toInt(),
                spirit = game0Data[base + 0x6C].toInt(),
                defense = game0Data[base + 0x6D].toInt(),
                speed = game0Data[base + 0x6E].toInt(),
            )

            val masterName = masterData.nameById[yokaiId]
            val detail = masterData.detailById[yokaiId]

            result.add(
                YokaiEntry(
                    slot = i,
                    handle = handle,
                    id = yokaiId,
                    name = when {
                        !masterName.isNullOrBlank() -> masterName
                        name.isBlank() -> "(名前なし)"
                        else -> name
                    },
                    level = level,
                    attackLevel = attackLevel,
                    techniqueLevel = techniqueLevel,
                    soultimateLevel = soultimateLevel,
                    attitudeId = attitudeId,
                    majimeCorrection = majimeCorrection,
                    stateFlags = stateFlags,
                    iva = iva,
                    ivb1 = ivb1,
                    ivb2 = ivb2,
                    cb = cb,
                    baseStats = detail?.baseStats,
                    growPattern = detail?.growPattern,
                    yokaiClass = detail?.yokaiClass,
                    equipHandle = equipHandle,
                )
            )
        }

        return result
    }

    fun applyEntries(baseGame0Data: ByteArray, entries: List<YokaiEntry>): ByteArray {
        val out = baseGame0Data.copyOf()
        val entriesBySlot = entries.associateBy { it.slot }

        for (slot in 0 until maxYokai) {
            val base = yokaiStart + slot * yokaiSize
            if (base + yokaiSize > out.size) break
            val existingHandle = readIntLe(out, base + 0x00).toLong() and 0xFFFFFFFFL
            val existingId = readIntLe(out, base + 0x04).toLong() and 0xFFFFFFFFL
            val entry = entriesBySlot[slot]
            if (entry == null) {
                if (existingId != 0L && existingId != 0xFFFFFFFFL) {
                    out.fill(0, base, base + yokaiSize)
                }
                continue
            }

            val isNewSlot = existingId == 0L || existingId == 0xFFFFFFFFL || existingHandle != entry.handle
            if (isNewSlot) {
                out.fill(0, base, base + yokaiSize)
                writeIntLe(out, base + 0x00, entry.handle.toInt())
                writeIntLe(out, base + 0x48, entry.equipHandle.toInt())
                val initialHp = (YokaiStatusCalculator.calculate(entry)?.hp ?: 1).coerceIn(1, 0xFFFF)
                writeUInt16Le(out, base + 0x5C, initialHp)
                writeUInt16Le(out, base + 0x72, ((entry.handle ushr 16) and 0xFFFFL).toInt())
            }

            writeIntLe(out, base + 0x04, entry.id.toInt())
            out[base + 0x74] = clamp(entry.level, 0, 255).toByte()
            out[base + 0x4E] = clamp(entry.attackLevel, 0, 99).toByte()
            out[base + 0x52] = clamp(entry.techniqueLevel, 0, 99).toByte()
            out[base + 0x56] = clamp(entry.soultimateLevel, 0, 99).toByte()
            out[base + 0x75] = clamp(entry.attitudeId, 0, 255).toByte()
            out[base + 0x76] = clamp(entry.majimeCorrection, 0, 255).toByte()
            out[base + 0x77] = clamp(entry.stateFlags, 0, 255).toByte()

            writeSignedByteStat5(out, base + 0x60, entry.iva)
            writePackedNibbleStat5(out, base + 0x65, entry.ivb1, entry.ivb2)
            writeSignedByteStat5(out, base + 0x6A, entry.cb)
        }

        return out
    }

    private fun writeSignedByteStat5(data: ByteArray, offset: Int, stat: Stat5) {
        val values = stat.values()
        for (i in values.indices) {
            data[offset + i] = clamp(
                values[i],
                Byte.MIN_VALUE.toInt(),
                Byte.MAX_VALUE.toInt(),
            ).toByte()
        }
    }

    private fun writePackedNibbleStat5(data: ByteArray, offset: Int, low: Stat5, high: Stat5) {
        val lowValues = low.values()
        val highValues = high.values()
        for (i in lowValues.indices) {
            val l = clamp(lowValues[i], 0, 15)
            val h = clamp(highValues[i], 0, 15)
            data[offset + i] = ((h shl 4) or l).toByte()
        }
    }

    private fun readIntLe(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun writeIntLe(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeUInt16Le(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun clamp(value: Int, min: Int, max: Int): Int {
        return when {
            value < min -> min
            value > max -> max
            else -> value
        }
    }
}
