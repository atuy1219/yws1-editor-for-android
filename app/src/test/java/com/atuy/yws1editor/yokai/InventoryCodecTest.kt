package com.atuy.yws1editor.yokai

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryCodecTest {
    private val codec = InventoryCodec()

    @Test
    fun decodesFirstAndLastEntriesWithLittleEndianIdsAndMaximumCounts() {
        val data = fixture()
        putU32(data, InventoryCodec.ITEM_OFFSET, 0x00001001)
        putU32(data, InventoryCodec.ITEM_OFFSET + 4, 0x89ABCDEF)
        data[InventoryCodec.ITEM_OFFSET + 8] = 7
        val lastItem = InventoryCodec.ITEM_OFFSET + (InventoryCodec.ITEM_COUNT - 1) * InventoryCodec.ITEM_STRIDE
        putU32(data, lastItem, 0x000010FF)
        putU32(data, lastItem + 4, 0x12345678)
        data[lastItem + 8] = 99

        putU32(data, InventoryCodec.EQUIPMENT_OFFSET, 0x00002000)
        putU32(data, InventoryCodec.EQUIPMENT_OFFSET + 4, 0x01020304)
        data[InventoryCodec.EQUIPMENT_OFFSET + 8] = 1
        val lastEquipment = InventoryCodec.EQUIPMENT_OFFSET +
            (InventoryCodec.EQUIPMENT_COUNT - 1) * InventoryCodec.EQUIPMENT_STRIDE
        putU32(data, lastEquipment, 0x00002063)
        putU32(data, lastEquipment + 4, 0xFEDCBA98)
        data[lastEquipment + 8] = 3
        data[lastEquipment + 12] = 2

        putU32(data, InventoryCodec.KEY_ITEM_OFFSET, 0x00003000)
        putU32(data, InventoryCodec.KEY_ITEM_OFFSET + 4, 0x0A0B0C0D)
        val lastKey = InventoryCodec.KEY_ITEM_OFFSET +
            (InventoryCodec.KEY_ITEM_COUNT - 1) * InventoryCodec.KEY_ITEM_STRIDE
        putU32(data, lastKey, 0x00003095)
        putU32(data, lastKey + 4, 0x80000001)

        val decoded = codec.decode(data)

        assertEquals(InventoryCodec.ITEM_COUNT, decoded.items.size)
        assertEquals(InventoryCodec.EQUIPMENT_COUNT, decoded.equipment.size)
        assertEquals(InventoryCodec.KEY_ITEM_COUNT, decoded.keyItems.size)
        assertEquals(0x89ABCDEFL, decoded.items.first().itemId)
        assertEquals(7, decoded.items.first().quantity)
        assertEquals(0x12345678L, decoded.items.last().itemId)
        assertEquals(99, decoded.items.last().quantity)
        assertEquals(0x01020304L, decoded.equipment.first().itemId)
        assertEquals(0xFEDCBA98L, decoded.equipment.last().itemId)
        assertEquals(3, decoded.equipment.last().ownedCount)
        assertEquals(2, decoded.equipment.last().equippedCount)
        assertEquals(0x0A0B0C0DL, decoded.keyItems.first().itemId)
        assertEquals(0x80000001L, decoded.keyItems.last().itemId)
    }

    @Test
    fun emptyEntriesAreReportedWithoutBeingDiscarded() {
        val decoded = codec.decode(fixture())

        assertFalse(decoded.items.first().isUsed)
        assertFalse(decoded.equipment.first().isUsed)
        assertFalse(decoded.keyItems.first().isUsed)
        assertEquals(0, decoded.items.first().quantity)
    }

    @Test
    fun rejectsTruncatedDataWithoutIndexOutOfBoundsException() {
        assertThrows(IOException::class.java) {
            codec.decode(ByteArray(InventoryCodec.KEY_ITEM_OFFSET + 7))
        }
    }

    @Test
    fun replacesOnlyExistingItemQuantityLowByte() {
        val data = fixture().also {
            putU32(it, InventoryCodec.ITEM_OFFSET, 0x00001000)
            putU32(it, InventoryCodec.ITEM_OFFSET + 4, 0x11223344)
            it[InventoryCodec.ITEM_OFFSET + 8] = 4
            it[InventoryCodec.ITEM_OFFSET + 9] = 0x55
            it[InventoryCodec.ITEM_OFFSET + 10] = 0x66
            it[InventoryCodec.ITEM_OFFSET + 11] = 0x77
        }

        val changed = codec.replaceItemQuantity(data, entryIndex = 0, newQuantity = 9, maximumQuantity = 20)

        assertEquals(4, data[InventoryCodec.ITEM_OFFSET + 8].toInt())
        assertEquals(9, changed[InventoryCodec.ITEM_OFFSET + 8].toInt())
        val expected = data.copyOf().also { it[InventoryCodec.ITEM_OFFSET + 8] = 9 }
        assertArrayEquals(expected, changed)
        assertEquals(0x55, changed[InventoryCodec.ITEM_OFFSET + 9].toInt() and 0xff)
    }

    @Test
    fun itemQuantityRequiresExistingEntryAndItemSpecificLimit() {
        val empty = fixture()
        assertThrows(IOException::class.java) {
            codec.replaceItemQuantity(empty, 0, 1, 99)
        }

        val used = fixture().also { putU32(it, InventoryCodec.ITEM_OFFSET + 4, 1) }
        assertThrows(IOException::class.java) {
            codec.replaceItemQuantity(used, 0, 11, 10)
        }
        assertThrows(IOException::class.java) {
            codec.replaceItemQuantity(used, 0, 1, 128)
        }
    }

    @Test
    fun replacesOnlyExistingItemId() {
        val data = fixture().also {
            putU32(it, InventoryCodec.ITEM_OFFSET, 0x00001000)
            putU32(it, InventoryCodec.ITEM_OFFSET + 4, 0x11223344)
            it[InventoryCodec.ITEM_OFFSET + 8] = 4
            it[InventoryCodec.ITEM_OFFSET + 9] = 0x55
            it[InventoryCodec.ITEM_OFFSET + 10] = 0x66
            it[InventoryCodec.ITEM_OFFSET + 11] = 0x77
        }

        val changed = codec.replaceItemId(data, entryIndex = 0, newItemId = 0xAABBCCDD)

        val expected = data.copyOf().also { putU32(it, InventoryCodec.ITEM_OFFSET + 4, 0xAABBCCDD) }
        assertArrayEquals(expected, changed)
        assertEquals(4, changed[InventoryCodec.ITEM_OFFSET + 8].toInt())
    }

    @Test
    fun itemIdRequiresExistingEntryAndNonZeroId() {
        val empty = fixture()
        assertThrows(IOException::class.java) {
            codec.replaceItemId(empty, 0, 1)
        }

        val used = fixture().also { putU32(it, InventoryCodec.ITEM_OFFSET + 4, 1) }
        assertThrows(IOException::class.java) {
            codec.replaceItemId(used, 0, 0)
        }
    }

    @Test
    fun rejectsEquipmentOwnedCountBelowEquippedCount() {
        val data = fixture().also {
            putU32(it, InventoryCodec.EQUIPMENT_OFFSET + 4, 0x10203040)
            it[InventoryCodec.EQUIPMENT_OFFSET + 8] = 1
            it[InventoryCodec.EQUIPMENT_OFFSET + 12] = 2
        }

        val error = assertThrows(IOException::class.java) { codec.decode(data) }
        assertTrue(error.message.orEmpty().contains("装備中数未満"))
    }

    @Test
    fun replacesOnlyExistingEquipmentId() {
        val data = fixture().also {
            putU32(it, InventoryCodec.EQUIPMENT_OFFSET, 0x00002000)
            putU32(it, InventoryCodec.EQUIPMENT_OFFSET + 4, 0x01020304)
            it[InventoryCodec.EQUIPMENT_OFFSET + 8] = 3
            it[InventoryCodec.EQUIPMENT_OFFSET + 12] = 2
        }

        val changed = codec.replaceEquipmentId(data, entryIndex = 0, newItemId = 0x55667788)

        val expected = data.copyOf().also { putU32(it, InventoryCodec.EQUIPMENT_OFFSET + 4, 0x55667788) }
        assertArrayEquals(expected, changed)
        assertEquals(3, changed[InventoryCodec.EQUIPMENT_OFFSET + 8].toInt())
        assertEquals(2, changed[InventoryCodec.EQUIPMENT_OFFSET + 12].toInt())
    }

    @Test
    fun rejectsNegativeSerializedCounts() {
        val data = fixture().also { it[InventoryCodec.ITEM_OFFSET + 8] = 0xff.toByte() }
        assertThrows(IOException::class.java) { codec.decode(data) }
    }

    @Test
    fun addsAndDeletesConsumeItemInEmptySlot() {
        val data = fixture()
        val handle = InventoryCodec.buildHandle(InventoryCodec.CATEGORY_CONSUME, slotIndex = 3, serial = 1)
        val added = codec.addItem(data, entryIndex = 3, handle = handle, itemId = 0x11223344L, quantity = 5)

        val decoded = codec.decode(added)
        assertTrue(decoded.items[3].isUsed)
        assertEquals(handle, decoded.items[3].handle)
        assertEquals(0x11223344L, decoded.items[3].itemId)
        assertEquals(5, decoded.items[3].quantity)

        assertThrows(IOException::class.java) {
            codec.addItem(added, entryIndex = 3, handle = handle, itemId = 0x55667788L, quantity = 1)
        }

        val deleted = codec.deleteItem(added, entryIndex = 3)
        val afterDelete = codec.decode(deleted)
        assertFalse(afterDelete.items[3].isUsed)
        assertEquals(0L, afterDelete.items[3].handle)
        assertEquals(0, afterDelete.items[3].quantity)
    }

    @Test
    fun addsAndDeletesEquipmentWithEquippedCountGuard() {
        val data = fixture()
        val handle = InventoryCodec.buildHandle(InventoryCodec.CATEGORY_EQUIPMENT, slotIndex = 2, serial = 4)
        val added = codec.addEquipment(data, entryIndex = 2, handle = handle, itemId = 0xAABBCCDDL, ownedCount = 3)

        val decoded = codec.decode(added)
        assertTrue(decoded.equipment[2].isUsed)
        assertEquals(handle, decoded.equipment[2].handle)
        assertEquals(0xAABBCCDDL, decoded.equipment[2].itemId)
        assertEquals(3, decoded.equipment[2].ownedCount)
        assertEquals(0, decoded.equipment[2].equippedCount)

        val equipped = codec.replaceEquipmentEquippedCount(added, entryIndex = 2, newEquippedCount = 1)
        assertThrows(IOException::class.java) {
            codec.deleteEquipment(equipped, entryIndex = 2)
        }

        val unequipped = codec.replaceEquipmentEquippedCount(equipped, entryIndex = 2, newEquippedCount = 0)
        val deleted = codec.deleteEquipment(unequipped, entryIndex = 2)
        val afterDelete = codec.decode(deleted)
        assertFalse(afterDelete.equipment[2].isUsed)
        assertEquals(0L, afterDelete.equipment[2].handle)
    }

    @Test
    fun allocatesUniqueGenericHandlesWithExpectedCategoryBits() {
        val existingItem = InventoryItemEntry(
            index = 0,
            handle = InventoryCodec.buildHandle(InventoryCodec.CATEGORY_CONSUME, 0, 5),
            itemId = 1L,
            quantity = 1,
            rawEntry = ByteArray(12),
        )
        val nextItemHandle = InventoryCodec.allocateItemHandle(listOf(existingItem), entryIndex = 1)
        assertEquals(0x00060001L, nextItemHandle)

        val existingEq = EquipmentEntry(
            index = 0,
            handle = InventoryCodec.buildHandle(InventoryCodec.CATEGORY_EQUIPMENT, 0, 7),
            itemId = 1L,
            ownedCount = 1,
            equippedCount = 0,
            rawEntry = ByteArray(16),
        )
        val nextEqHandle = InventoryCodec.allocateEquipmentHandle(listOf(existingEq), entryIndex = 4)
        assertEquals(0x00081004L, nextEqHandle)
    }

    @Test
    fun addsAndDeletesKeyItemInEmptySlot() {
        val data = fixture()
        val handle = InventoryCodec.buildHandle(InventoryCodec.CATEGORY_IMPORTANT, slotIndex = 5, serial = 2)
        val added = codec.addKeyItem(data, entryIndex = 5, handle = handle, itemId = 0x13572468L)

        val decoded = codec.decode(added)
        assertTrue(decoded.keyItems[5].isUsed)
        assertEquals(handle, decoded.keyItems[5].handle)
        assertEquals(0x13572468L, decoded.keyItems[5].itemId)

        assertThrows(IOException::class.java) {
            codec.addKeyItem(added, entryIndex = 5, handle = handle, itemId = 0x24681357L)
        }

        val deleted = codec.deleteKeyItem(added, entryIndex = 5)
        val afterDelete = codec.decode(deleted)
        assertFalse(afterDelete.keyItems[5].isUsed)
        assertEquals(0L, afterDelete.keyItems[5].handle)
        assertEquals(0L, afterDelete.keyItems[5].itemId)
    }

    @Test
    fun allocatesKeyItemHandleWithCategory2() {
        val existingKey = KeyItemEntry(
            index = 0,
            handle = InventoryCodec.buildHandle(InventoryCodec.CATEGORY_IMPORTANT, 0, 9),
            itemId = 1L,
            rawEntry = ByteArray(8),
        )
        val nextKeyHandle = InventoryCodec.allocateKeyItemHandle(listOf(existingKey), entryIndex = 3)
        assertEquals(0x000A2003L, nextKeyHandle)
    }

    private fun fixture(): ByteArray = ByteArray(
        InventoryCodec.KEY_ITEM_OFFSET + InventoryCodec.KEY_ITEM_COUNT * InventoryCodec.KEY_ITEM_STRIDE,
    )

    private fun putU32(data: ByteArray, offset: Int, value: Long) {
        repeat(4) { index -> data[offset + index] = (value ushr (index * 8)).toByte() }
    }
}
