package com.atuy.yws1editor.yokai

import java.io.IOException

data class InventoryItemEntry(
    val index: Int,
    val handle: Long,
    val itemId: Long,
    val quantity: Int,
    val rawEntry: ByteArray,
) {
    val isUsed: Boolean get() = itemId != 0L
}

data class EquipmentEntry(
    val index: Int,
    val handle: Long,
    val itemId: Long,
    val ownedCount: Int,
    val equippedCount: Int,
    val rawEntry: ByteArray,
) {
    val isUsed: Boolean get() = itemId != 0L
}

data class KeyItemEntry(
    val index: Int,
    val handle: Long,
    val itemId: Long,
    val rawEntry: ByteArray,
) {
    val isUsed: Boolean get() = itemId != 0L
}

data class InventorySnapshot(
    val items: List<InventoryItemEntry>,
    val equipment: List<EquipmentEntry>,
    val keyItems: List<KeyItemEntry>,
)

class InventoryCodec {
    companion object {
        const val ITEM_OFFSET = 0x0628
        const val ITEM_COUNT = 256
        const val ITEM_STRIDE = 12
        const val EQUIPMENT_OFFSET = 0x1234
        const val EQUIPMENT_COUNT = 100
        const val EQUIPMENT_STRIDE = 16
        const val KEY_ITEM_OFFSET = 0x1880
        const val KEY_ITEM_COUNT = 150
        const val KEY_ITEM_STRIDE = 8

        const val CATEGORY_CONSUME = 0
        const val CATEGORY_EQUIPMENT = 1
        const val CATEGORY_IMPORTANT = 2

        private const val HANDLE_FIELD = 0x00
        private const val ID_FIELD = 0x04
        private const val QUANTITY_FIELD = 0x08
        private const val EQUIPPED_FIELD = 0x0c
        private const val SERIALIZED_SIGNED_BYTE_MAX = 127

        /**
         * Matches yw::util::GENERIC_HANDLE<u32, 12, 4, 16>:
         * bits 0..11 = slotIndex, bits 12..15 = category, bits 16..31 = serial.
         */
        fun buildHandle(category: Int, slotIndex: Int, serial: Int): Long {
            val s = serial and 0xFFFF
            val c = category and 0x0F
            val idx = slotIndex and 0x0FFF
            return ((s.toLong() shl 16) or (c.toLong() shl 12) or idx.toLong()) and 0xFFFFFFFFL
        }

        fun allocateItemHandle(items: List<InventoryItemEntry>, entryIndex: Int): Long {
            return allocateHandle(
                existingHandles = items.asSequence().filter { it.isUsed }.map { it.handle },
                category = CATEGORY_CONSUME,
                slotIndex = entryIndex,
            )
        }

        fun allocateEquipmentHandle(equipment: List<EquipmentEntry>, entryIndex: Int): Long {
            return allocateHandle(
                existingHandles = equipment.asSequence().filter { it.isUsed }.map { it.handle },
                category = CATEGORY_EQUIPMENT,
                slotIndex = entryIndex,
            )
        }

        fun allocateKeyItemHandle(keyItems: List<KeyItemEntry>, entryIndex: Int): Long {
            return allocateHandle(
                existingHandles = keyItems.asSequence().filter { it.isUsed }.map { it.handle },
                category = CATEGORY_IMPORTANT,
                slotIndex = entryIndex,
            )
        }

        private fun allocateHandle(
            existingHandles: Sequence<Long>,
            category: Int,
            slotIndex: Int,
        ): Long {
            val usedHandles = existingHandles.toSet()
            val maxSerial = usedHandles.maxOfOrNull { ((it ushr 16) and 0xFFFFL).toInt() } ?: 0
            var serial = if (maxSerial in 1 until 0xFFFF) maxSerial + 1 else 1
            repeat(0xFFFF) {
                val candidate = buildHandle(category, slotIndex, serial)
                if (candidate != 0L && candidate !in usedHandles) {
                    return candidate
                }
                serial = if (serial >= 0xFFFF) 1 else serial + 1
            }
            return buildHandle(category, slotIndex, 1)
        }
    }

    fun decode(gameData: ByteArray): InventorySnapshot {
        SaveDataBinary.requireRange(gameData, ITEM_OFFSET, ITEM_COUNT * ITEM_STRIDE, "どうぐ領域")
        SaveDataBinary.requireRange(
            gameData,
            EQUIPMENT_OFFSET,
            EQUIPMENT_COUNT * EQUIPMENT_STRIDE,
            "そうび領域",
        )
        SaveDataBinary.requireRange(
            gameData,
            KEY_ITEM_OFFSET,
            KEY_ITEM_COUNT * KEY_ITEM_STRIDE,
            "だいじなもの領域",
        )

        val items = List(ITEM_COUNT) { index ->
            val offset = ITEM_OFFSET + index * ITEM_STRIDE
            InventoryItemEntry(
                index = index,
                handle = SaveDataBinary.readUInt32Le(gameData, offset + HANDLE_FIELD),
                itemId = SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD),
                quantity = readSignedCount(gameData, offset + QUANTITY_FIELD, "どうぐ[$index]"),
                rawEntry = gameData.copyOfRange(offset, offset + ITEM_STRIDE),
            )
        }
        val equipment = List(EQUIPMENT_COUNT) { index ->
            val offset = EQUIPMENT_OFFSET + index * EQUIPMENT_STRIDE
            val owned = readSignedCount(gameData, offset + QUANTITY_FIELD, "そうび[$index]の所持数")
            val equipped = readSignedCount(gameData, offset + EQUIPPED_FIELD, "そうび[$index]の装備中数")
            val itemId = SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD)
            if (itemId != 0L && owned < equipped) {
                throw IOException("そうび[$index]の所持数が装備中数未満です")
            }
            EquipmentEntry(
                index = index,
                handle = SaveDataBinary.readUInt32Le(gameData, offset + HANDLE_FIELD),
                itemId = itemId,
                ownedCount = owned,
                equippedCount = equipped,
                rawEntry = gameData.copyOfRange(offset, offset + EQUIPMENT_STRIDE),
            )
        }
        val keyItems = List(KEY_ITEM_COUNT) { index ->
            val offset = KEY_ITEM_OFFSET + index * KEY_ITEM_STRIDE
            KeyItemEntry(
                index = index,
                handle = SaveDataBinary.readUInt32Le(gameData, offset + HANDLE_FIELD),
                itemId = SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD),
                rawEntry = gameData.copyOfRange(offset, offset + KEY_ITEM_STRIDE),
            )
        }
        return InventorySnapshot(items, equipment, keyItems)
    }

    /**
     * Adds a new consume item into an empty slot.
     * DeserializeConsume scans all 256 slots and skips itemId == 0.
     */
    fun addItem(
        gameData: ByteArray,
        entryIndex: Int,
        handle: Long,
        itemId: Long,
        quantity: Int,
        maximumQuantity: Int = 99,
    ): ByteArray {
        if (entryIndex !in 0 until ITEM_COUNT) throw IOException("どうぐentry番号が不正です")
        SaveDataBinary.requireRange(gameData, ITEM_OFFSET, ITEM_COUNT * ITEM_STRIDE, "どうぐ領域")
        if (itemId == 0L) throw IOException("どうぐIDに0は指定できません")
        if (handle == 0L) throw IOException("どうぐハンドルに0は指定できません")
        if (maximumQuantity !in 0..SERIALIZED_SIGNED_BYTE_MAX) {
            throw IOException("どうぐ数量上限が不正です")
        }
        if (quantity !in 1..maximumQuantity) {
            throw IOException("新規どうぐ数量は1～${maximumQuantity}の範囲で指定してください")
        }

        val offset = ITEM_OFFSET + entryIndex * ITEM_STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD) != 0L) {
            throw IOException("どうぐ[$entryIndex]はすでに使用中です")
        }
        val out = gameData.copyOf()
        out.fill(0, offset, offset + ITEM_STRIDE)
        writeUInt32Le(out, offset + HANDLE_FIELD, handle)
        writeUInt32Le(out, offset + ID_FIELD, itemId)
        out[offset + QUANTITY_FIELD] = quantity.toByte()
        return out
    }

    /**
     * Deletes an existing consume item by zero-clearing its 12-byte slot.
     */
    fun deleteItem(
        gameData: ByteArray,
        entryIndex: Int,
    ): ByteArray {
        if (entryIndex !in 0 until ITEM_COUNT) throw IOException("どうぐentry番号が不正です")
        SaveDataBinary.requireRange(gameData, ITEM_OFFSET, ITEM_COUNT * ITEM_STRIDE, "どうぐ領域")
        val offset = ITEM_OFFSET + entryIndex * ITEM_STRIDE
        val out = gameData.copyOf()
        out.fill(0, offset, offset + ITEM_STRIDE)
        return out
    }

    /**
     * Changes only the low byte of an existing item's serialized quantity.
     * Limited to 0-99.
     */
    fun replaceItemQuantity(
        gameData: ByteArray,
        entryIndex: Int,
        newQuantity: Int,
        maximumQuantity: Int = 99,
    ): ByteArray {
        if (entryIndex !in 0 until ITEM_COUNT) throw IOException("どうぐentry番号が不正です")
        SaveDataBinary.requireRange(gameData, ITEM_OFFSET, ITEM_COUNT * ITEM_STRIDE, "どうぐ領域")
        if (maximumQuantity !in 0..SERIALIZED_SIGNED_BYTE_MAX) {
            throw IOException("どうぐ数量上限が不正です")
        }
        if (newQuantity !in 0..maximumQuantity) {
            throw IOException("どうぐ数量は0～${maximumQuantity}の範囲で指定してください")
        }

        val offset = ITEM_OFFSET + entryIndex * ITEM_STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD) == 0L) {
            throw IOException("空欄のどうぐentryは変更できません")
        }
        val out = gameData.copyOf()
        out[offset + QUANTITY_FIELD] = newQuantity.toByte()
        return out
    }

    /**
     * Changes only the item kind of an existing inventory entry.
     * Quantity and unknown fields are preserved.
     */
    fun replaceItemId(
        gameData: ByteArray,
        entryIndex: Int,
        newItemId: Long,
    ): ByteArray {
        if (entryIndex !in 0 until ITEM_COUNT) throw IOException("どうぐentry番号が不正です")
        SaveDataBinary.requireRange(gameData, ITEM_OFFSET, ITEM_COUNT * ITEM_STRIDE, "どうぐ領域")
        if (newItemId == 0L) throw IOException("どうぐID 0への変更は削除扱いになるため実装していません")

        val offset = ITEM_OFFSET + entryIndex * ITEM_STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD) == 0L) {
            throw IOException("空欄のどうぐentryは変更できません")
        }
        val out = gameData.copyOf()
        writeUInt32Le(out, offset + ID_FIELD, newItemId)
        return out
    }

    /**
     * Adds a new equipment item into an empty slot with equippedCount = 0.
     * Existing equipment handles are left untouched to preserve yokai +0x48 references.
     */
    fun addEquipment(
        gameData: ByteArray,
        entryIndex: Int,
        handle: Long,
        itemId: Long,
        ownedCount: Int,
    ): ByteArray {
        if (entryIndex !in 0 until EQUIPMENT_COUNT) throw IOException("そうびentry番号が不正です")
        SaveDataBinary.requireRange(gameData, EQUIPMENT_OFFSET, EQUIPMENT_COUNT * EQUIPMENT_STRIDE, "そうび領域")
        if (itemId == 0L) throw IOException("そうびIDに0は指定できません")
        if (handle == 0L) throw IOException("そうびハンドルに0は指定できません")
        if (ownedCount !in 1..99) {
            throw IOException("新規そうび所持数は1～99の範囲で指定してください")
        }

        val offset = EQUIPMENT_OFFSET + entryIndex * EQUIPMENT_STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD) != 0L) {
            throw IOException("そうび[$entryIndex]はすでに使用中です")
        }
        val out = gameData.copyOf()
        out.fill(0, offset, offset + EQUIPMENT_STRIDE)
        writeUInt32Le(out, offset + HANDLE_FIELD, handle)
        writeUInt32Le(out, offset + ID_FIELD, itemId)
        out[offset + QUANTITY_FIELD] = ownedCount.toByte()
        out[offset + EQUIPPED_FIELD] = 0
        return out
    }

    /**
     * Deletes an equipment entry only when equippedCount == 0.
     */
    fun deleteEquipment(
        gameData: ByteArray,
        entryIndex: Int,
    ): ByteArray {
        if (entryIndex !in 0 until EQUIPMENT_COUNT) throw IOException("そうびentry番号が不正です")
        SaveDataBinary.requireRange(gameData, EQUIPMENT_OFFSET, EQUIPMENT_COUNT * EQUIPMENT_STRIDE, "そうび領域")
        val offset = EQUIPMENT_OFFSET + entryIndex * EQUIPMENT_STRIDE
        val itemId = SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD)
        if (itemId != 0L) {
            val equippedCount = readSignedCount(gameData, offset + EQUIPPED_FIELD, "そうび[$entryIndex]の装備中数")
            if (equippedCount > 0) {
                throw IOException("装備中(${equippedCount})のそうび[$entryIndex]は削除できません")
            }
        }
        val out = gameData.copyOf()
        out.fill(0, offset, offset + EQUIPMENT_STRIDE)
        return out
    }

    /**
     * Updates the equipped count of an existing equipment entry (e.g. when unequipping a deleted yokai).
     */
    fun replaceEquipmentEquippedCount(
        gameData: ByteArray,
        entryIndex: Int,
        newEquippedCount: Int,
    ): ByteArray {
        if (entryIndex !in 0 until EQUIPMENT_COUNT) throw IOException("そうびentry番号が不正です")
        SaveDataBinary.requireRange(gameData, EQUIPMENT_OFFSET, EQUIPMENT_COUNT * EQUIPMENT_STRIDE, "そうび領域")
        val offset = EQUIPMENT_OFFSET + entryIndex * EQUIPMENT_STRIDE
        val itemId = SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD)
        if (itemId == 0L) {
            throw IOException("空欄のそうびentryは変更できません")
        }
        val ownedCount = readSignedCount(gameData, offset + QUANTITY_FIELD, "そうび[$entryIndex]の所持数")
        if (newEquippedCount !in 0..ownedCount) {
            throw IOException("そうび[$entryIndex]の装備中数は0～${ownedCount}の範囲で指定してください")
        }
        val out = gameData.copyOf()
        out[offset + EQUIPPED_FIELD] = newEquippedCount.toByte()
        return out
    }

    /**
     * Changes the owned count of equipment. The equipped count must remain <= owned count.
     * Limited to 0-99.
     */
    fun replaceEquipmentOwnedCount(
        gameData: ByteArray,
        entryIndex: Int,
        newOwnedCount: Int,
    ): ByteArray {
        if (entryIndex !in 0 until EQUIPMENT_COUNT) throw IOException("そうびentry番号が不正です")
        SaveDataBinary.requireRange(gameData, EQUIPMENT_OFFSET, EQUIPMENT_COUNT * EQUIPMENT_STRIDE, "そうび領域")
        if (newOwnedCount !in 0..99) {
            throw IOException("そうび所持数は0～99の範囲で指定してください")
        }

        val offset = EQUIPMENT_OFFSET + entryIndex * EQUIPMENT_STRIDE
        val itemId = SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD)
        if (itemId == 0L) {
            throw IOException("空欄のそうびentryは変更できません")
        }
        val equippedCount = readSignedCount(gameData, offset + EQUIPPED_FIELD, "そうび[$entryIndex]の装備中数")
        if (newOwnedCount < equippedCount) {
            throw IOException("そうび[$entryIndex]の所持数は装備中数(${equippedCount})以上である必要があります")
        }

        val out = gameData.copyOf()
        out[offset + QUANTITY_FIELD] = newOwnedCount.toByte()
        return out
    }

    /**
     * Changes only the equipment kind of an existing equipment entry.
     * Owned/equipped counts and unknown fields are preserved.
     */
    fun replaceEquipmentId(
        gameData: ByteArray,
        entryIndex: Int,
        newItemId: Long,
    ): ByteArray {
        if (entryIndex !in 0 until EQUIPMENT_COUNT) throw IOException("そうびentry番号が不正です")
        SaveDataBinary.requireRange(gameData, EQUIPMENT_OFFSET, EQUIPMENT_COUNT * EQUIPMENT_STRIDE, "そうび領域")
        if (newItemId == 0L) throw IOException("そうびID 0への変更は削除扱いになるため実装していません")

        val offset = EQUIPMENT_OFFSET + entryIndex * EQUIPMENT_STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD) == 0L) {
            throw IOException("空欄のそうびentryは変更できません")
        }
        val out = gameData.copyOf()
        writeUInt32Le(out, offset + ID_FIELD, newItemId)
        return out
    }

    /**
     * Adds a new key item (だいじなもの) into an empty slot.
     * DeserializeImportant scans all 150 slots and skips itemId == 0.
     */
    fun addKeyItem(
        gameData: ByteArray,
        entryIndex: Int,
        handle: Long,
        itemId: Long,
    ): ByteArray {
        if (entryIndex !in 0 until KEY_ITEM_COUNT) throw IOException("だいじなものentry番号が不正です")
        SaveDataBinary.requireRange(gameData, KEY_ITEM_OFFSET, KEY_ITEM_COUNT * KEY_ITEM_STRIDE, "だいじなもの領域")
        if (itemId == 0L) throw IOException("だいじなものIDに0は指定できません")
        if (handle == 0L) throw IOException("だいじなものハンドルに0は指定できません")

        val offset = KEY_ITEM_OFFSET + entryIndex * KEY_ITEM_STRIDE
        if (SaveDataBinary.readUInt32Le(gameData, offset + ID_FIELD) != 0L) {
            throw IOException("だいじなもの[$entryIndex]はすでに使用中です")
        }
        val out = gameData.copyOf()
        out.fill(0, offset, offset + KEY_ITEM_STRIDE)
        writeUInt32Le(out, offset + HANDLE_FIELD, handle)
        writeUInt32Le(out, offset + ID_FIELD, itemId)
        return out
    }

    /**
     * Deletes an existing key item by zero-clearing its 8-byte slot.
     */
    fun deleteKeyItem(
        gameData: ByteArray,
        entryIndex: Int,
    ): ByteArray {
        if (entryIndex !in 0 until KEY_ITEM_COUNT) throw IOException("だいじなものentry番号が不正です")
        SaveDataBinary.requireRange(gameData, KEY_ITEM_OFFSET, KEY_ITEM_COUNT * KEY_ITEM_STRIDE, "だいじなもの領域")
        val offset = KEY_ITEM_OFFSET + entryIndex * KEY_ITEM_STRIDE
        val out = gameData.copyOf()
        out.fill(0, offset, offset + KEY_ITEM_STRIDE)
        return out
    }

    private fun readSignedCount(data: ByteArray, offset: Int, label: String): Int {
        SaveDataBinary.requireRange(data, offset, 1, label)
        val value = data[offset].toInt()
        if (value < 0) throw IOException("$label が負数です")
        return value
    }

    private fun writeUInt32Le(data: ByteArray, offset: Int, value: Long) {
        SaveDataBinary.requireRange(data, offset, 4, "u32")
        repeat(4) { index -> data[offset + index] = ((value ushr (index * 8)) and 0xff).toByte() }
    }
}
