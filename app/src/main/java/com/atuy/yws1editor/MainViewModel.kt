package com.atuy.yws1editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atuy.yws1editor.yokai.MainBinCodec
import com.atuy.yws1editor.yokai.MainBinBackupInfo
import com.atuy.yws1editor.yokai.MainBinDecoded
import com.atuy.yws1editor.yokai.InventoryCodec
import com.atuy.yws1editor.yokai.PartyCodec
import com.atuy.yws1editor.yokai.PartyMemberEntry
import com.atuy.yws1editor.yokai.InventoryItemEntry
import com.atuy.yws1editor.yokai.EquipmentEntry
import com.atuy.yws1editor.yokai.KeyItemEntry
import com.atuy.yws1editor.yokai.GashaStateCodec
import com.atuy.yws1editor.yokai.GashaStateEntry
import com.atuy.yws1editor.yokai.GashaPredictor
import com.atuy.yws1editor.yokai.GashaPrizeEntry
import com.atuy.yws1editor.yokai.DailySimpleFlag
import com.atuy.yws1editor.yokai.DailySystemCodec
import com.atuy.yws1editor.yokai.DailySystemState
import com.atuy.yws1editor.yokai.SasuraiCodec
import com.atuy.yws1editor.yokai.SasuraiEncounterOption
import com.atuy.yws1editor.yokai.SasuraiResident
import com.atuy.yws1editor.yokai.SaveDataBinary
import com.atuy.yws1editor.yokai.SaveDomainMasterData
import com.atuy.yws1editor.yokai.SaveInfo
import com.atuy.yws1editor.yokai.SaveInfoCodec
import com.atuy.yws1editor.yokai.Stat5
import com.atuy.yws1editor.yokai.YokaiAttitude
import com.atuy.yws1editor.yokai.YokaiEncyclopediaCodec
import com.atuy.yws1editor.yokai.YokaiEncyclopediaEntry
import com.atuy.yws1editor.yokai.StatGroup
import com.atuy.yws1editor.yokai.YokaiEntry
import com.atuy.yws1editor.yokai.YokaiMasterData
import com.atuy.yws1editor.yokai.YokaiParser
import com.atuy.yws1editor.yokai.YokaiStatRules
import com.atuy.yws1editor.yokai.ShizukuFileGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class AppScreen {
    Startup,
    Editor,
}

enum class EditorTopTab(val label: String) {
    Yokai("妖怪"),
    Party("パーティ"),
    Item("どうぐ"),
    Equipment("そうび"),
    KeyItem("だいじなもの"),
    Gasha("ガシャ"),
    Sasurai("さすらい荘"),
    Daily("一日一回系"),
    Info("情報"),
    Encyclopedia("妖怪大辞典"),
}

data class SaveSlotCard(
    val sectionName: String,
    val title: String,
    val subtitle: String,
    val hasData: Boolean = true,
    val displayName: String? = null,
    val playTimeText: String? = null,
    val saveDateText: String? = null,
    val yokaiCount: Int? = null,
)

data class YokaiOption(
    val id: Long,
    val name: String,
)

data class ItemKindOption(
    val id: Long,
    val name: String,
)

private val DEFAULT_STARTUP_SLOTS = listOf(
    SaveSlotCard(sectionName = "game0.yw", title = "オートセーブ", subtitle = "game0.yw"),
    SaveSlotCard(sectionName = "game1.yw", title = "にっき1", subtitle = "game1.yw"),
    SaveSlotCard(sectionName = "game2.yw", title = "にっき2", subtitle = "game2.yw"),
    SaveSlotCard(sectionName = "game3.yw", title = "にっき3", subtitle = "game3.yw"),
)

data class EditorUiState(
    val currentScreen: AppScreen = AppScreen.Startup,
    val selectedTopTab: EditorTopTab = EditorTopTab.Yokai,
    val expandedYokaiSlot: Int? = null,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val message: String = "",
    val entries: List<YokaiEntry> = emptyList(),
    val selectedSlot: Int? = null,
    val selectedSection: String = "game0.yw",
    val loaded: Boolean = false,
    val attitudes: List<YokaiAttitude> = emptyList(),
    val yokaiOptions: List<YokaiOption> = emptyList(),
    val startupSaveSlots: List<SaveSlotCard> = DEFAULT_STARTUP_SLOTS,
    val backupItems: List<MainBinBackupInfo> = emptyList(),
    val backupsLoading: Boolean = false,
    val backupsCreating: Boolean = false,
    val backupsRestoring: Boolean = false,
    val playHours: Int = 0,
    val playMinutes: Int = 0,
    val money: Int = 0,
    val playerName: String = "",
    val playerNameError: String? = null,
    val saveYear: Int = 2026,
    val saveMonth: Int = 1,
    val saveDay: Int = 1,
    val saveHour: Int = 0,
    val saveMinute: Int = 0,
    val startupSlotsLoaded: Boolean = false,
    val isCheatMode: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val inventoryItems: List<InventoryItemEntry> = emptyList(),
    val partyMembers: List<PartyMemberEntry> = emptyList(),
    val equipmentItems: List<EquipmentEntry> = emptyList(),
    val keyItems: List<KeyItemEntry> = emptyList(),
    val gashaStates: List<GashaStateEntry> = emptyList(),
    val gashaPrizeEntries: List<GashaPrizeEntry> = emptyList(),
    val sasuraiResidents: List<SasuraiResident> = emptyList(),
    val sasuraiEncounterOptions: List<SasuraiEncounterOption> = emptyList(),
    val dailySystems: DailySystemState = DailySystemState.EMPTY,
    val encyclopediaEntries: List<YokaiEncyclopediaEntry> = emptyList(),
    val itemNames: Map<Long, String> = emptyMap(),
    val equipmentNames: Map<Long, String> = emptyMap(),
    val keyItemNames: Map<Long, String> = emptyMap(),
    val itemKindOptions: List<ItemKindOption> = emptyList(),
    val equipmentKindOptions: List<ItemKindOption> = emptyList(),
    val safeItemQuantityCeilings: Map<Int, Int> = emptyMap(),
)

class MainViewModel : ViewModel() {

    companion object {
        private const val CHEAT_LEVEL_MAX = 255
        private const val SIGNED_STAT_MIN = -128
        private const val SIGNED_STAT_MAX = 127
        private const val NORMAL_LEVEL_MAX = 99
        private const val NORMAL_CB_TOTAL_MAX = 20
    }

    val editableSections = listOf("game0.yw", "game1.yw", "game2.yw", "game3.yw")

    private val gateway = ShizukuFileGateway()
    private val codec = MainBinCodec()
    private val inventoryCodec = InventoryCodec()
    private val partyCodec = PartyCodec()
    private val gashaCodec = GashaStateCodec()
    private var gashaPredictor = GashaPredictor(emptyList())
    private val sasuraiCodec = SasuraiCodec()
    private val dailySystemCodec = DailySystemCodec()
    private val encyclopediaCodec = YokaiEncyclopediaCodec()
    private var masterData = YokaiMasterData.EMPTY
    private var saveDomainMasterData = SaveDomainMasterData.EMPTY
    private var parser = YokaiParser(masterData)

    private var decodedMainBin: MainBinDecoded? = null
    private val fileOperationMutex = Mutex()
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    fun setSaveDomainMasterData(data: SaveDomainMasterData) {
        saveDomainMasterData = data
        _uiState.update {
            it.copy(
                itemNames = data.itemNames,
                equipmentNames = data.equipmentNames,
                keyItemNames = data.keyItemNames,
                itemKindOptions = buildItemKindOptions(data.itemNames),
                equipmentKindOptions = buildItemKindOptions(data.equipmentNames),
                sasuraiEncounterOptions = data.sasuraiEncounterOptions,
                gashaPrizeEntries = data.gashaPrizeEntries,
            )
        }
        gashaPredictor = GashaPredictor(data.gashaPrizeEntries)
    }

    fun setMasterData(data: YokaiMasterData) {
        viewModelScope.launch {
            fileOperationMutex.withLock {
                masterData = data
                parser = YokaiParser(masterData)

                _uiState.update {
                    it.copy(
                        attitudes = masterData.attitudes,
                        yokaiOptions = buildYokaiOptions(masterData),
                    )
                }

                val decoded = decodedMainBin ?: return@withLock
                val sectionName = _uiState.value.selectedSection
                val section = decoded.sections[sectionName] ?: return@withLock
                val currentSlot = _uiState.value.selectedSlot
                val currentEntries = _uiState.value.entries
                val refreshedEntries = if (currentEntries.isEmpty()) {
                    withContext(Dispatchers.Default) { parser.parse(section.decryptedData) }
                } else {
                    currentEntries.map { entry ->
                        val detail = masterData.detailById[entry.id]
                        entry.copy(
                            name = masterData.nameById[entry.id] ?: entry.name,
                            baseStats = detail?.baseStats,
                            growPattern = detail?.growPattern,
                            yokaiClass = detail?.yokaiClass,
                        )
                    }
                }

                _uiState.update {
                    val refreshedEncyclopediaEntries = if (it.encyclopediaEntries.isEmpty()) {
                        encyclopediaCodec.decode(section.decryptedData, masterData)
                    } else {
                        refreshEncyclopediaEntries(it.encyclopediaEntries)
                    }
                    it.copy(
                        entries = refreshedEntries,
                        partyMembers = refreshPartyMembers(it.partyMembers, refreshedEntries),
                        encyclopediaEntries = refreshedEncyclopediaEntries,
                        attitudes = masterData.attitudes,
                        selectedSlot = currentSlot?.takeIf { slot ->
                            refreshedEntries.any { entry -> entry.slot == slot }
                        } ?: refreshedEntries.firstOrNull()?.slot,
                    )
                }
            }
        }
    }

    fun load(path: String) {
        val sectionName = _uiState.value.selectedSection
        viewModelScope.launch {
            fileOperationMutex.withLock {
                _uiState.update { it.copy(loading = true, message = "main.bin 読み込み中...") }
                runCatching {
                    withContext(Dispatchers.IO) {
                        val raw = gateway.readBytes(path)
                        buildLoadedData(codec.decode(raw), sectionName, path)
                    }
                }.onSuccess { loadedData ->
                    decodedMainBin = loadedData.decoded
                    applyLoadedData(loadedData, message = "")
                }.onFailure { e ->
                    decodedMainBin = null
                    _uiState.update {
                        it.copy(
                            loading = false,
                            loaded = false,
                            entries = emptyList(),
                            inventoryItems = emptyList(),
                            partyMembers = emptyList(),
                            equipmentItems = emptyList(),
                            keyItems = emptyList(),
                            gashaStates = emptyList(),
                            sasuraiResidents = emptyList(),
                            dailySystems = DailySystemState.EMPTY,
                            encyclopediaEntries = emptyList(),
                            safeItemQuantityCeilings = emptyMap(),
                            expandedYokaiSlot = null,
                            selectedSlot = null,
                            startupSaveSlots = DEFAULT_STARTUP_SLOTS,
                            backupItems = emptyList(),
                            playHours = 0,
                            playMinutes = 0,
                            money = 0,
                            playerName = "",
                            playerNameError = null,
                            saveYear = 2026,
                            saveMonth = 1,
                            saveDay = 1,
                            saveHour = 0,
                            saveMinute = 0,
                            startupSlotsLoaded = false,
                            message = "読み込み失敗: ${e.message}",
                        )
                    }
                }
            }
        }
    }

    fun loadStartupSlots(path: String) {
        if (_uiState.value.loading) return

        viewModelScope.launch {
            fileOperationMutex.withLock {
                _uiState.update { it.copy(loading = true, message = "セーブ情報を読み込み中...") }
                val selectedSection = _uiState.value.selectedSection
                runCatching {
                    withContext(Dispatchers.IO) {
                        val decoded = codec.decode(gateway.readBytes(path))
                        val startupSlots = buildStartupSlots(decoded)
                        val headData = decoded.sections["head.yw"]?.decryptedData
                        val selectedInfo = decoded.sections[selectedSection]?.let { section ->
                            if (headData == null) null else {
                                SaveInfoCodec.parse(section.decryptedData, headData, selectedSection)
                            }
                        }
                        StartupLoadData(decoded, startupSlots, selectedInfo)
                    }
                }.onSuccess { loadedData ->
                    decodedMainBin = loadedData.decoded
                    _uiState.update {
                        it.copy(
                            loading = false,
                            startupSaveSlots = loadedData.startupSlots,
                            playHours = loadedData.selectedInfo?.playHours ?: it.playHours,
                            playMinutes = loadedData.selectedInfo?.playMinutes ?: it.playMinutes,
                            money = loadedData.selectedInfo?.money ?: it.money,
                            playerName = loadedData.selectedInfo?.playerName ?: it.playerName,
                            playerNameError = null,
                            saveYear = loadedData.selectedInfo?.saveYear ?: it.saveYear,
                            saveMonth = loadedData.selectedInfo?.saveMonth ?: it.saveMonth,
                            saveDay = loadedData.selectedInfo?.saveDay ?: it.saveDay,
                            saveHour = loadedData.selectedInfo?.saveHour ?: it.saveHour,
                            saveMinute = loadedData.selectedInfo?.saveMinute ?: it.saveMinute,
                            startupSlotsLoaded = true,
                            message = "セーブ情報を更新しました",
                        )
                    }
                }.onFailure { e ->
                    decodedMainBin = null
                    _uiState.update {
                        it.copy(
                            loading = false,
                            loaded = false,
                            startupSlotsLoaded = false,
                            message = "セーブ情報の読み込み失敗: ${e.message}",
                        )
                    }
                }
            }
        }
    }

    fun save(path: String) {
        viewModelScope.launch {
            fileOperationMutex.withLock {
                val decoded = decodedMainBin ?: run {
                    _uiState.update { it.copy(message = "先に main.bin を読み込んでください") }
                    return@withLock
                }
                val snapshot = _uiState.value
                val sectionName = snapshot.selectedSection
                val section = decoded.sections[sectionName] ?: run {
                    _uiState.update { it.copy(message = "$sectionName が見つかりません") }
                    return@withLock
                }
                val headSection = decoded.sections["head.yw"] ?: run {
                    _uiState.update { it.copy(message = "head.yw が見つかりません") }
                    return@withLock
                }

                _uiState.update { it.copy(saving = true, message = "保存中...") }
                runCatching {
                    withContext(Dispatchers.IO) {
                        val saveInfo = SaveInfo(
                            playHours = snapshot.playHours,
                            playMinutes = snapshot.playMinutes,
                            money = snapshot.money,
                            playerName = snapshot.playerName,
                            saveYear = snapshot.saveYear,
                            saveMonth = snapshot.saveMonth,
                            saveDay = snapshot.saveDay,
                            saveHour = snapshot.saveHour,
                            saveMinute = snapshot.saveMinute,
                        )
                        val withYokai = parser.applyEntries(section.decryptedData, snapshot.entries)
                        val withInventory = snapshot.inventoryItems.fold(withYokai) { current, item ->
                            val originalHandle = readUInt32LeFromRaw(item.rawEntry, 0)
                            val originalItemId = readUInt32LeFromRaw(item.rawEntry, 4)
                            val originalQuantity = item.rawEntry.getOrNull(8)?.toInt()
                            when {
                                !item.isUsed && originalItemId != 0L -> {
                                    inventoryCodec.deleteItem(current, item.index)
                                }
                                !item.isUsed -> current
                                originalItemId == 0L || item.handle != originalHandle -> {
                                    val cleared = if (originalItemId != 0L) {
                                        inventoryCodec.deleteItem(current, item.index)
                                    } else {
                                        current
                                    }
                                    inventoryCodec.addItem(
                                        gameData = cleared,
                                        entryIndex = item.index,
                                        handle = item.handle,
                                        itemId = item.itemId,
                                        quantity = item.quantity,
                                        maximumQuantity = snapshot.safeItemQuantityCeilings[item.index] ?: 99,
                                    )
                                }
                                else -> {
                                    val withItemId = if (item.itemId != originalItemId) {
                                        inventoryCodec.replaceItemId(
                                            gameData = current,
                                            entryIndex = item.index,
                                            newItemId = item.itemId,
                                        )
                                    } else {
                                        current
                                    }
                                    if (item.quantity != originalQuantity) {
                                        inventoryCodec.replaceItemQuantity(
                                            gameData = withItemId,
                                            entryIndex = item.index,
                                            newQuantity = item.quantity,
                                            maximumQuantity = snapshot.safeItemQuantityCeilings[item.index]
                                                ?: error("どうぐ[${item.index}]の安全上限がありません"),
                                        )
                                    } else {
                                        withItemId
                                    }
                                }
                            }
                        }
                        val withEquipment = snapshot.equipmentItems.fold(withInventory) { current, item ->
                            val originalHandle = readUInt32LeFromRaw(item.rawEntry, 0)
                            val originalItemId = readUInt32LeFromRaw(item.rawEntry, 4)
                            val originalOwnedCount = item.rawEntry.getOrNull(8)?.toInt()
                            val originalEquippedCount = item.rawEntry.getOrNull(12)?.toInt()
                            when {
                                !item.isUsed && originalItemId != 0L -> {
                                    val prepared = if ((originalEquippedCount ?: 0) > 0 && item.equippedCount == 0) {
                                        inventoryCodec.replaceEquipmentEquippedCount(current, item.index, 0)
                                    } else {
                                        current
                                    }
                                    inventoryCodec.deleteEquipment(prepared, item.index)
                                }
                                !item.isUsed -> current
                                originalItemId == 0L || item.handle != originalHandle -> {
                                    val cleared = if (originalItemId != 0L) {
                                        val prepared = if ((originalEquippedCount ?: 0) > 0) {
                                            inventoryCodec.replaceEquipmentEquippedCount(current, item.index, 0)
                                        } else {
                                            current
                                        }
                                        inventoryCodec.deleteEquipment(prepared, item.index)
                                    } else {
                                        current
                                    }
                                    inventoryCodec.addEquipment(
                                        gameData = cleared,
                                        entryIndex = item.index,
                                        handle = item.handle,
                                        itemId = item.itemId,
                                        ownedCount = item.ownedCount,
                                    )
                                }
                                else -> {
                                    val withEquipmentId = if (item.itemId != originalItemId) {
                                        inventoryCodec.replaceEquipmentId(
                                            gameData = current,
                                            entryIndex = item.index,
                                            newItemId = item.itemId,
                                        )
                                    } else {
                                        current
                                    }
                                    val withEquippedCount = if (item.equippedCount != originalEquippedCount) {
                                        inventoryCodec.replaceEquipmentEquippedCount(
                                            gameData = withEquipmentId,
                                            entryIndex = item.index,
                                            newEquippedCount = item.equippedCount,
                                        )
                                    } else {
                                        withEquipmentId
                                    }
                                    if (item.ownedCount != originalOwnedCount) {
                                        inventoryCodec.replaceEquipmentOwnedCount(
                                            gameData = withEquippedCount,
                                            entryIndex = item.index,
                                            newOwnedCount = item.ownedCount,
                                        )
                                    } else {
                                        withEquippedCount
                                    }
                                }
                            }
                        }
                        val withKeyItems = snapshot.keyItems.fold(withEquipment) { current, item ->
                            val originalHandle = readUInt32LeFromRaw(item.rawEntry, 0)
                            val originalItemId = readUInt32LeFromRaw(item.rawEntry, 4)
                            when {
                                !item.isUsed && originalItemId != 0L ->
                                    inventoryCodec.deleteKeyItem(current, item.index)
                                !item.isUsed -> current
                                originalItemId == 0L || item.handle != originalHandle -> {
                                    val cleared = if (originalItemId != 0L) {
                                        inventoryCodec.deleteKeyItem(current, item.index)
                                    } else {
                                        current
                                    }
                                    inventoryCodec.addKeyItem(
                                        gameData = cleared,
                                        entryIndex = item.index,
                                        handle = item.handle,
                                        itemId = item.itemId,
                                    )
                                }
                                else -> current
                            }
                        }
                        val withGasha = snapshot.gashaStates.fold(withKeyItems) { current, entry ->
                            gashaCodec.replaceEntry(current, entry)
                        }
                        val withPartySynced = partyCodec.syncCollectionWithYokaiHandles(
                            gameData = withGasha,
                            validHandles = snapshot.entries.map { it.handle },
                        )
                        val withParty = if (snapshot.partyMembers.isEmpty()) {
                            withPartySynced
                        } else {
                            partyCodec.replacePartyMembers(
                                gameData = withPartySynced,
                                handles = snapshot.partyMembers.map { it.yokaiHandle },
                            )
                        }
                        val withSasurai = snapshot.sasuraiResidents.fold(withParty) { current, resident ->
                            val slotOffset = SasuraiCodec.OFFSET + resident.index * SasuraiCodec.STRIDE
                            val wasUsedInSave = SaveDataBinary.readUInt32Le(current, slotOffset) != 0L
                            when {
                                !resident.isUsed && wasUsedInSave ->
                                    sasuraiCodec.deleteResident(current, resident.index)
                                resident.isUsed && !wasUsedInSave ->
                                    sasuraiCodec.addResident(
                                        gameData = current,
                                        index = resident.index,
                                        rawEntry = resident.rawEntry,
                                    )
                                resident.isUsed && wasUsedInSave ->
                                    sasuraiCodec.replaceResidentEntry(
                                        gameData = current,
                                        index = resident.index,
                                        rawEntry = resident.rawEntry,
                                    )
                                else -> current
                            }
                        }
                        val withDailySystems = dailySystemCodec.apply(
                            gameData = withSasurai,
                            state = snapshot.dailySystems,
                        )
                        val withEncyclopedia = encyclopediaCodec.applyEntries(
                            gameData = withDailySystems,
                            entries = snapshot.encyclopediaEntries,
                        )
                        val writeResult = SaveInfoCodec.apply(
                            baseGameData = withEncyclopedia,
                            baseHeadData = headSection.decryptedData,
                            sectionName = sectionName,
                            info = saveInfo,
                        )
                        val withGamePatched = codec.replaceSection(decoded, sectionName, writeResult.gameData)
                        val decodedWithGame = codec.decode(withGamePatched)
                        val updatedMainBin = codec.replaceSection(decodedWithGame, "head.yw", writeResult.headData)
                        val verified = codec.decode(updatedMainBin)
                        val loadedData = buildLoadedData(verified, sectionName, path)

                        gateway.backup(path)
                        gateway.writeBytes(path, updatedMainBin)
                        loadedData
                    }
                }.onSuccess { loadedData ->
                    decodedMainBin = loadedData.decoded
                    applyLoadedData(
                        loadedData,
                        message = "$sectionName を保存しました（バックアップ作成済み）",
                    )
                }.onFailure { e ->
                    _uiState.update { it.copy(saving = false, message = "保存失敗: ${e.message}") }
                }
            }
        }
    }

    fun setSection(sectionName: String) {
        if (sectionName !in editableSections) return

        val decoded = decodedMainBin
        if (decoded == null) {
            _uiState.update { it.copy(selectedSection = sectionName) }
            return
        }

        val target = decoded.sections[sectionName]
        if (target == null) {
            _uiState.update {
                it.copy(
                    selectedSection = sectionName,
                    loaded = false,
                    entries = emptyList(),
                    inventoryItems = emptyList(),
                    partyMembers = emptyList(),
                    equipmentItems = emptyList(),
                    keyItems = emptyList(),
                    gashaStates = emptyList(),
                    sasuraiResidents = emptyList(),
                    dailySystems = DailySystemState.EMPTY,
                    encyclopediaEntries = emptyList(),
                    safeItemQuantityCeilings = emptyMap(),
                    expandedYokaiSlot = null,
                    selectedSlot = null,
                    message = "$sectionName は main.bin 内に見つかりません",
                )
            }
            return
        }

        val entries = parser.parse(target.decryptedData)
        val domains = parseSaveDomains(target.decryptedData)
        val headSection = decoded.sections["head.yw"]
        val saveInfo = headSection?.let {
            SaveInfoCodec.parse(target.decryptedData, it.decryptedData, sectionName)
        }
        _uiState.update {
            it.copy(
                selectedSection = sectionName,
                loaded = true,
                entries = entries,
                inventoryItems = domains.inventoryItems,
                partyMembers = domains.partyMembers,
                equipmentItems = domains.equipmentItems,
                keyItems = domains.keyItems,
                gashaStates = domains.gashaStates,
                gashaPrizeEntries = saveDomainMasterData.gashaPrizeEntries,
                sasuraiResidents = domains.sasuraiResidents,
                dailySystems = domains.dailySystems,
                encyclopediaEntries = domains.encyclopediaEntries,
                safeItemQuantityCeilings = safeQuantityCeilings(domains.inventoryItems),
                attitudes = masterData.attitudes,
                expandedYokaiSlot = null,
                selectedSlot = entries.firstOrNull()?.slot,
                playHours = saveInfo?.playHours ?: it.playHours,
                playMinutes = saveInfo?.playMinutes ?: it.playMinutes,
                money = saveInfo?.money ?: it.money,
                playerName = saveInfo?.playerName ?: it.playerName,
                playerNameError = null,
                saveYear = saveInfo?.saveYear ?: it.saveYear,
                saveMonth = saveInfo?.saveMonth ?: it.saveMonth,
                saveDay = saveInfo?.saveDay ?: it.saveDay,
                saveHour = saveInfo?.saveHour ?: it.saveHour,
                saveMinute = saveInfo?.saveMinute ?: it.saveMinute,
                message = "$sectionName に切り替えました",
                hasUnsavedChanges = false,
            )
        }
    }

    fun openEditorForSection(path: String, sectionName: String) {
        if (sectionName !in editableSections) return
        setSection(sectionName)
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Editor,
                selectedTopTab = EditorTopTab.Yokai,
                expandedYokaiSlot = null,
                hasUnsavedChanges = false,
            )
        }
        load(path)
    }

    fun backToStartup() {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Startup,
                startupSlotsLoaded = false,
                hasUnsavedChanges = false,
            )
        }
    }

    fun refreshBackups(path: String) {
        viewModelScope.launch {
            fileOperationMutex.withLock {
                _uiState.update { it.copy(backupsLoading = true, message = "バックアップ一覧を取得中...") }
                runCatching {
                    withContext(Dispatchers.IO) { gateway.listManagedBackups(path) }
                }.onSuccess { items ->
                    _uiState.update {
                        it.copy(
                            backupsLoading = false,
                            backupItems = items,
                            message = "バックアップ一覧を更新しました",
                        )
                    }
                }.onFailure { e ->
                    _uiState.update {
                        it.copy(
                            backupsLoading = false,
                            message = "バックアップ一覧取得失敗: ${e.message}",
                        )
                    }
                }
            }
        }
    }

    fun createBackup(path: String, backupName: String, backupEpochMillis: Long) {
        viewModelScope.launch {
            fileOperationMutex.withLock {
                _uiState.update { it.copy(backupsCreating = true, message = "バックアップ作成中...") }
                runCatching {
                    withContext(Dispatchers.IO) {
                        gateway.createManagedBackup(path, backupEpochMillis, backupName)
                        gateway.listManagedBackups(path)
                    }
                }.onSuccess { items ->
                    _uiState.update {
                        it.copy(
                            backupsCreating = false,
                            backupItems = items,
                            message = "バックアップを作成しました",
                        )
                    }
                }.onFailure { e ->
                    _uiState.update {
                        it.copy(
                            backupsCreating = false,
                            message = "バックアップ作成失敗: ${e.message}",
                        )
                    }
                }
            }
        }
    }

    fun restoreBackup(path: String, backupFileName: String) {
        val sectionName = _uiState.value.selectedSection
        if (decodedMainBin == null) {
            _uiState.update { it.copy(message = "先に main.bin を読み込んでください") }
            return
        }

        viewModelScope.launch {
            fileOperationMutex.withLock {
                _uiState.update { it.copy(backupsRestoring = true, message = "バックアップを復元中...") }
                runCatching {
                    withContext(Dispatchers.IO) {
                        val backupBytes = gateway.readManagedBackup(path, backupFileName)
                        val decoded = codec.decode(backupBytes)
                        val loadedData = buildLoadedData(decoded, sectionName, path)
                        gateway.backup(path)
                        gateway.writeBytes(path, backupBytes)
                        loadedData
                    }
                }.onSuccess { loadedData ->
                    decodedMainBin = loadedData.decoded
                    applyLoadedData(loadedData, message = "バックアップを復元しました")
                }.onFailure { e ->
                    _uiState.update {
                        it.copy(
                            backupsRestoring = false,
                            message = "バックアップ復元失敗: ${e.message}",
                        )
                    }
                }
            }
        }
    }

    fun selectTopTab(tab: EditorTopTab) {
        _uiState.update {
            it.copy(
                selectedTopTab = tab,
                expandedYokaiSlot = if (tab == EditorTopTab.Yokai) it.expandedYokaiSlot else null,
            )
        }
    }

    fun toggleYokaiExpanded(slot: Int) {
        _uiState.update {
            it.copy(expandedYokaiSlot = if (it.expandedYokaiSlot == slot) null else slot)
        }
    }

    fun select(slot: Int) {
        _uiState.update { it.copy(selectedSlot = slot) }
    }

    fun updateItemQuantity(entryIndex: Int, quantity: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val normalized = quantity.coerceIn(0, 99)
            val updated = state.inventoryItems.map { item ->
                if (item.index == entryIndex && item.isUsed) item.copy(quantity = normalized) else item
            }
            state.copy(
                inventoryItems = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.inventoryItems,
            )
        }
    }

    fun updateItemKind(entryIndex: Int, itemId: Long) {
        if (isFileOperationBusy()) return
        if (itemId !in saveDomainMasterData.itemNames) return
        _uiState.update { state ->
            val updated = state.inventoryItems.map { item ->
                if (item.index == entryIndex && item.isUsed) item.copy(itemId = itemId) else item
            }
            state.copy(
                inventoryItems = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.inventoryItems,
            )
        }
    }

    fun updateEquipmentKind(entryIndex: Int, itemId: Long) {
        if (isFileOperationBusy()) return
        if (itemId !in saveDomainMasterData.equipmentNames) return
        _uiState.update { state ->
            val updated = state.equipmentItems.map { item ->
                if (item.index == entryIndex && item.isUsed) item.copy(itemId = itemId) else item
            }
            state.copy(
                equipmentItems = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.equipmentItems,
            )
        }
    }

    fun updateEquipmentOwnedCount(entryIndex: Int, ownedCount: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val normalized = ownedCount.coerceIn(0, 99)
            val updated = state.equipmentItems.map { item ->
                if (item.index == entryIndex && item.isUsed) {
                    if (normalized < item.equippedCount) {
                        item.copy(ownedCount = item.equippedCount)
                    } else {
                        item.copy(ownedCount = normalized)
                    }
                } else {
                    item
                }
            }
            state.copy(
                equipmentItems = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.equipmentItems,
            )
        }
    }

    fun addItem(itemId: Long, quantity: Int) {
        if (isFileOperationBusy()) return
        if (itemId !in saveDomainMasterData.itemNames) return
        val normalizedQty = quantity.coerceIn(1, 99)
        _uiState.update { state ->
            val existing = state.inventoryItems.firstOrNull { it.isUsed && it.itemId == itemId }
            if (existing != null) {
                val name = saveDomainMasterData.itemNames[itemId] ?: "ID"
                return@update state.copy(message = "$name はすでに所持しています (slot ${existing.index})")
            }
            val emptySlot = state.inventoryItems.firstOrNull { !it.isUsed }
                ?: return@update state.copy(message = "どうぐの空き枠がありません（最大${InventoryCodec.ITEM_COUNT}枠）")
            val handle = InventoryCodec.allocateItemHandle(state.inventoryItems, emptySlot.index)
            val updated = state.inventoryItems.map { item ->
                if (item.index == emptySlot.index) {
                    InventoryItemEntry(
                        index = emptySlot.index,
                        handle = handle,
                        itemId = itemId,
                        quantity = normalizedQty,
                        rawEntry = emptySlot.rawEntry,
                    )
                } else {
                    item
                }
            }
            val updatedCeilings = state.safeItemQuantityCeilings + (emptySlot.index to 99)
            val name = saveDomainMasterData.itemNames[itemId] ?: "どうぐ"
            state.copy(
                inventoryItems = updated,
                safeItemQuantityCeilings = updatedCeilings,
                hasUnsavedChanges = true,
                message = "$name を追加しました (slot ${emptySlot.index})",
            )
        }
    }

    fun deleteItem(entryIndex: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val target = state.inventoryItems.firstOrNull { it.index == entryIndex && it.isUsed }
                ?: return@update state
            val updated = state.inventoryItems.map { item ->
                if (item.index == entryIndex) {
                    item.copy(handle = 0L, itemId = 0L, quantity = 0)
                } else {
                    item
                }
            }
            val name = saveDomainMasterData.itemNames[target.itemId] ?: "どうぐ"
            state.copy(
                inventoryItems = updated,
                hasUnsavedChanges = true,
                message = "$name を削除しました (slot $entryIndex)",
            )
        }
    }

    fun addEquipment(itemId: Long, ownedCount: Int) {
        if (isFileOperationBusy()) return
        if (itemId !in saveDomainMasterData.equipmentNames) return
        val normalizedOwned = ownedCount.coerceIn(1, 99)
        _uiState.update { state ->
            val existing = state.equipmentItems.firstOrNull { it.isUsed && it.itemId == itemId }
            if (existing != null) {
                val name = saveDomainMasterData.equipmentNames[itemId] ?: "ID"
                return@update state.copy(message = "$name はすでに所持しています (slot ${existing.index})")
            }
            val emptySlot = state.equipmentItems.firstOrNull { !it.isUsed }
                ?: return@update state.copy(message = "そうびの空き枠がありません（最大${InventoryCodec.EQUIPMENT_COUNT}枠）")
            val handle = InventoryCodec.allocateEquipmentHandle(state.equipmentItems, emptySlot.index)
            val updated = state.equipmentItems.map { item ->
                if (item.index == emptySlot.index) {
                    EquipmentEntry(
                        index = emptySlot.index,
                        handle = handle,
                        itemId = itemId,
                        ownedCount = normalizedOwned,
                        equippedCount = 0,
                        rawEntry = emptySlot.rawEntry,
                    )
                } else {
                    item
                }
            }
            val name = saveDomainMasterData.equipmentNames[itemId] ?: "そうび"
            state.copy(
                equipmentItems = updated,
                hasUnsavedChanges = true,
                message = "$name を追加しました (slot ${emptySlot.index})",
            )
        }
    }

    fun deleteEquipment(entryIndex: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val target = state.equipmentItems.firstOrNull { it.index == entryIndex && it.isUsed }
                ?: return@update state
            if (target.equippedCount > 0) {
                return@update state.copy(message = "装備中(${target.equippedCount})のそうびは削除できません")
            }
            val updated = state.equipmentItems.map { item ->
                if (item.index == entryIndex) {
                    item.copy(handle = 0L, itemId = 0L, ownedCount = 0, equippedCount = 0)
                } else {
                    item
                }
            }
            val name = saveDomainMasterData.equipmentNames[target.itemId] ?: "そうび"
            state.copy(
                equipmentItems = updated,
                hasUnsavedChanges = true,
                message = "$name を削除しました (slot $entryIndex)",
            )
        }
    }

    fun addKeyItem(itemId: Long) {
        if (isFileOperationBusy()) return
        if (itemId !in saveDomainMasterData.keyItemNames) return
        _uiState.update { state ->
            val existing = state.keyItems.firstOrNull { it.isUsed && it.itemId == itemId }
            if (existing != null) {
                val name = saveDomainMasterData.keyItemNames[itemId] ?: "ID"
                return@update state.copy(message = "$name はすでに所持しています (slot ${existing.index})")
            }
            val emptySlot = state.keyItems.firstOrNull { !it.isUsed }
                ?: return@update state.copy(message = "だいじなものの空き枠がありません（最大${InventoryCodec.KEY_ITEM_COUNT}枠）")
            val handle = InventoryCodec.allocateKeyItemHandle(state.keyItems, emptySlot.index)
            val updated = state.keyItems.map { item ->
                if (item.index == emptySlot.index) {
                    KeyItemEntry(
                        index = emptySlot.index,
                        handle = handle,
                        itemId = itemId,
                        rawEntry = emptySlot.rawEntry,
                    )
                } else {
                    item
                }
            }
            val name = saveDomainMasterData.keyItemNames[itemId] ?: "だいじなもの"
            state.copy(
                keyItems = updated,
                hasUnsavedChanges = true,
                message = "$name を追加しました (slot ${emptySlot.index})",
            )
        }
    }

    fun deleteKeyItem(entryIndex: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val target = state.keyItems.firstOrNull { it.index == entryIndex && it.isUsed }
                ?: return@update state
            val updated = state.keyItems.map { item ->
                if (item.index == entryIndex) {
                    item.copy(handle = 0L, itemId = 0L)
                } else {
                    item
                }
            }
            val name = saveDomainMasterData.keyItemNames[target.itemId] ?: "だいじなもの"
            state.copy(
                keyItems = updated,
                hasUnsavedChanges = true,
                message = "$name を削除しました (slot $entryIndex)",
            )
        }
    }

    fun addYokai(yokaiId: Long, level: Int) {
        if (isFileOperationBusy()) return
        val maxLevel = if (_uiState.value.isCheatMode) CHEAT_LEVEL_MAX else NORMAL_LEVEL_MAX
        val normalizedLevel = level.coerceIn(1, maxLevel)
        _uiState.update { state ->
            val usedSlots = state.entries.map { it.slot }.toSet()
            val emptySlot = (0 until YokaiParser.MAX_YOKAI).firstOrNull { it !in usedSlots }
                ?: return@update state.copy(message = "妖怪の空き枠がありません（最大${YokaiParser.MAX_YOKAI}体）")
            val handle = YokaiParser.allocateHandle(state.entries, emptySlot)
            val detail = masterData.detailById[yokaiId]
            val name = masterData.nameById[yokaiId] ?: "(名前なし)"
            val newEntry = YokaiEntry(
                slot = emptySlot,
                handle = handle,
                id = yokaiId,
                name = name,
                level = normalizedLevel,
                attackLevel = 1,
                techniqueLevel = 1,
                soultimateLevel = 1,
                attitudeId = 1,
                majimeCorrection = 0,
                stateFlags = 0,
                iva = YokaiStatRules.normalizeIva(Stat5(0, 0, 0, 0, 0), detail?.yokaiClass),
                ivb1 = Stat5(2, 2, 2, 2, 2),
                ivb2 = Stat5(0, 0, 0, 0, 0),
                cb = Stat5(0, 0, 0, 0, 0),
                baseStats = detail?.baseStats,
                growPattern = detail?.growPattern,
                yokaiClass = detail?.yokaiClass,
                equipHandle = 0L,
            )
            val updatedEntries = (state.entries + newEntry).sortedBy { it.slot }
            val updatedEncyclopedia = state.encyclopediaEntries.map { enc ->
                if (enc.id == yokaiId) enc.copy(met = true, owned = true) else enc
            }
            state.copy(
                entries = updatedEntries,
                expandedYokaiSlot = emptySlot,
                encyclopediaEntries = updatedEncyclopedia,
                hasUnsavedChanges = true,
                message = "$name を追加しました (Slot $emptySlot)",
            )
        }
    }

    fun deleteYokai(slot: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val target = state.entries.firstOrNull { it.slot == slot } ?: return@update state
            if (state.entries.size <= 1) {
                return@update state.copy(message = "最後の1体の妖怪は削除できません")
            }
            if (!state.isCheatMode && (target.stateFlags and YokaiParser.STATE_FLAG_PT_LOCK) != 0) {
                return@update state.copy(message = "おわかれ不可（ロック中）の妖怪は削除できません")
            }
            val inParty = state.partyMembers.any { it.yokaiHandle == target.handle }
            val activePartyCount = state.partyMembers.count { it.yokaiHandle != 0L }
            if (inParty && activePartyCount <= 1) {
                return@update state.copy(message = "パーティ最後の1体は削除できません")
            }
            val updatedEntries = state.entries.filterNot { it.slot == slot }
            val updatedParty = state.partyMembers.map { member ->
                if (member.yokaiHandle == target.handle) {
                    member.copy(yokaiHandle = 0L, yokaiSlot = null, yokaiName = "未設定")
                } else {
                    member
                }
            }
            val updatedEquipment = if (target.equipHandle != 0L) {
                state.equipmentItems.map { eq ->
                    if (eq.isUsed && eq.handle == target.equipHandle && eq.equippedCount > 0) {
                        eq.copy(equippedCount = eq.equippedCount - 1)
                    } else {
                        eq
                    }
                }
            } else {
                state.equipmentItems
            }
            state.copy(
                entries = updatedEntries,
                expandedYokaiSlot = if (state.expandedYokaiSlot == slot) null else state.expandedYokaiSlot,
                selectedSlot = if (state.selectedSlot == slot) null else state.selectedSlot,
                partyMembers = updatedParty,
                equipmentItems = updatedEquipment,
                hasUnsavedChanges = true,
                message = "${target.name} を削除しました (Slot $slot)",
            )
        }
    }

    fun advanceGashaState(slotIndex: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = state.gashaStates.map { entry ->
                if (entry.index == slotIndex) gashaPredictor.advance(entry, 1) else entry
            }
            state.copy(
                gashaStates = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.gashaStates,
                message = "${GashaStateCodec.SLOT_INFO[slotIndex]?.name ?: "slot $slotIndex"} のstateを1回進めました",
            )
        }
    }

    fun advanceGashaToPrize(slotIndex: Int, configKey: Long) {
        if (isFileOperationBusy()) return
        val state = _uiState.value
        val entry = state.gashaStates.firstOrNull { it.index == slotIndex } ?: return
        val prize = state.gashaPrizeEntries.firstOrNull { it.slot == slotIndex && it.configKey == configKey }
            ?: return
        val advanceCount = runCatching {
            gashaPredictor.advanceCountUntilPrize(entry, configKey)
        }.getOrElse { error ->
            _uiState.update { it.copy(message = "ガシャ予測失敗: ${error.message}") }
            return
        }
        if (advanceCount == null) {
            _uiState.update { it.copy(message = "${prize.name} は10000回先までに見つかりません") }
            return
        }
        _uiState.update { current ->
            val updatedEntry = gashaPredictor.advance(entry, advanceCount)
            val updated = current.gashaStates.map {
                if (it.index == slotIndex) updatedEntry else it
            }
            current.copy(
                gashaStates = updated,
                hasUnsavedChanges = current.hasUnsavedChanges || updated != current.gashaStates,
                message = if (advanceCount == 0) {
                    "次回はすでに ${prize.name} です"
                } else {
                    "${GashaStateCodec.SLOT_INFO[slotIndex]?.name ?: "slot $slotIndex"} を${advanceCount}回分進め、次回を ${prize.name} にしました"
                },
            )
        }
    }

    fun updateSasuraiEncounter(residentIndex: Int, encounterId: Long) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val option = state.sasuraiEncounterOptions.firstOrNull { it.encounterId == encounterId }
                ?: return@update state
            val updated = state.sasuraiResidents.map { resident ->
                if (resident.index == residentIndex && resident.isUsed) {
                    sasuraiCodec.replaceEncounter(resident, option)
                } else {
                    resident
                }
            }
            state.copy(
                sasuraiResidents = updated,
                hasUnsavedChanges = state.hasUnsavedChanges ||
                    updated.map { it.encounterId } != state.sasuraiResidents.map { it.encounterId },
            )
        }
    }

    fun addSasuraiResident(encounterId: Long, displayName: String) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val option = state.sasuraiEncounterOptions.firstOrNull { it.encounterId == encounterId }
                ?: return@update state
            val emptySlot = state.sasuraiResidents.firstOrNull { !it.isUsed }
                ?: return@update state.copy(message = "さすらい荘の空き枠がありません（最大${SasuraiCodec.ENTRY_COUNT}枠）")
            val templateRaw = state.sasuraiResidents.firstOrNull { it.isUsed }?.rawEntry
            val nextSeq = ((state.sasuraiResidents.filter { it.isUsed }.maxOfOrNull { it.sequence } ?: 0) + 1)
                .let { if (it >= 0x10000) 1 else it }
            val resolvedName = displayName.trim().ifEmpty { option.representativeName }
            val created = sasuraiCodec.createResident(
                index = emptySlot.index,
                option = option,
                sequence = nextSeq,
                displayName = resolvedName,
                templateRaw = templateRaw,
            )
            val updated = state.sasuraiResidents.map { resident ->
                if (resident.index == emptySlot.index) created else resident
            }
            state.copy(
                sasuraiResidents = updated,
                hasUnsavedChanges = true,
                message = "${option.representativeName} をさすらい荘に追加しました (slot ${emptySlot.index + 1})",
            )
        }
    }

    fun deleteSasuraiResident(residentIndex: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val target = state.sasuraiResidents.firstOrNull { it.index == residentIndex && it.isUsed }
                ?: return@update state
            val cleared = SasuraiResident(
                index = target.index,
                isUsed = false,
                sequence = 0,
                state = 0,
                encounterId = 0L,
                displayName = "",
                yokai = emptyList(),
                statusByte = 0,
                rawEntry = ByteArray(SasuraiCodec.STRIDE),
            )
            val updated = state.sasuraiResidents.map { resident ->
                if (resident.index == residentIndex) cleared else resident
            }
            state.copy(
                sasuraiResidents = updated,
                hasUnsavedChanges = true,
                message = "さすらい荘 slot ${residentIndex + 1} の住人を削除しました",
            )
        }
    }

    fun updateDailyBattle(flagIndex: Int, foughtToday: Boolean) {
        updateDailySystems { state -> dailySystemCodec.setBattle(state, flagIndex, foughtToday) }
    }

    fun setAllDailyBattles(foughtToday: Boolean) {
        updateDailySystems { state -> dailySystemCodec.setAllBattles(state, foughtToday) }
    }

    fun resetDailyGasha() {
        updateDailySystems(
            message = "妖怪ガシャの日次使用回数と報酬フラグをリセットしました",
        ) { state -> dailySystemCodec.resetGasha(state) }
    }

    fun resetDailySasurai() {
        updateDailySystems(
            message = "さすらい荘の日次抽選と報酬数をリセットしました",
        ) { state -> dailySystemCodec.resetSasurai(state) }
    }

    fun updateDailySimpleFlag(definition: DailySimpleFlag, usedToday: Boolean) {
        updateDailySystems { state -> dailySystemCodec.setSimpleFlag(state, definition, usedToday) }
    }

    fun resetAllDailySystems() {
        updateDailySystems(message = "すべての日次制限を解除しました") { state ->
            dailySystemCodec.resetAll(state)
        }
    }

    private fun updateDailySystems(
        message: String? = null,
        updater: (DailySystemState) -> DailySystemState,
    ) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = updater(state.dailySystems)
            state.copy(
                dailySystems = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.dailySystems,
                message = message ?: state.message,
            )
        }
    }

    fun updateEncyclopediaMet(yokaiId: Long, met: Boolean) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = state.encyclopediaEntries.map { entry ->
                if (entry.id == yokaiId) {
                    if (met) entry.copy(met = true) else entry.copy(met = false, owned = false, isNew = false)
                } else {
                    entry
                }
            }
            state.copy(
                encyclopediaEntries = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.encyclopediaEntries,
            )
        }
    }

    fun updateEncyclopediaOwned(yokaiId: Long, owned: Boolean) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = state.encyclopediaEntries.map { entry ->
                if (entry.id == yokaiId) {
                    if (owned) entry.copy(met = true, owned = true) else entry.copy(owned = false)
                } else {
                    entry
                }
            }
            state.copy(
                encyclopediaEntries = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.encyclopediaEntries,
            )
        }
    }

    fun updateEncyclopediaNew(yokaiId: Long, isNew: Boolean) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = state.encyclopediaEntries.map { entry ->
                if (entry.id == yokaiId) {
                    if (isNew) entry.copy(met = true, isNew = true) else entry.copy(isNew = false)
                } else {
                    entry
                }
            }
            state.copy(
                encyclopediaEntries = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.encyclopediaEntries,
            )
        }
    }

    fun syncEncyclopediaFromOwnedYokai() {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val ownedIds = state.entries.map { it.id }.toSet()
            if (ownedIds.isEmpty()) return@update state
            val updated = state.encyclopediaEntries.map { entry ->
                if (entry.id in ownedIds) entry.copy(met = true, owned = true) else entry
            }
            state.copy(
                encyclopediaEntries = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.encyclopediaEntries,
                message = "所持妖怪を妖怪大辞典へ反映しました",
            )
        }
    }

    fun updatePartyMember(position: Int, yokaiHandle: Long) {
        if (isFileOperationBusy()) return
        if (position !in 0 until PartyCodec.PARTY_SIZE) return
        _uiState.update { state ->
            val selectedEntry = state.entries.firstOrNull { it.handle == yokaiHandle } ?: return@update state
            val currentMembers = normalizePartyMembers(state.partyMembers, state.entries)
            val previousMember = currentMembers[position]
            val swappedPosition = currentMembers.indexOfFirst {
                it.position != position && it.yokaiHandle == yokaiHandle
            }
            val updated = currentMembers.map { member ->
                when (member.position) {
                    position -> partyMemberFromEntry(member.position, selectedEntry)
                    swappedPosition -> previousMember.copy(position = member.position)
                    else -> member
                }
            }
            state.copy(
                partyMembers = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.partyMembers,
            )
        }
    }

    fun removePartyMember(position: Int) {
        if (isFileOperationBusy()) return
        if (position !in 0 until PartyCodec.PARTY_SIZE) return
        _uiState.update { state ->
            val currentMembers = normalizePartyMembers(state.partyMembers, state.entries)
            val updated = currentMembers.map { member ->
                if (member.position == position) {
                    PartyMemberEntry(position, 0L, null, "未設定")
                } else {
                    member
                }
            }
            state.copy(
                partyMembers = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.partyMembers,
            )
        }
    }

    fun setCheatMode(enabled: Boolean) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val normalizedEntries = if (enabled) {
                state.entries
            } else {
                state.entries.map { normalizeForNormalMode(it) }
            }
            state.copy(
                isCheatMode = enabled,
                entries = normalizedEntries,
                hasUnsavedChanges = state.hasUnsavedChanges || normalizedEntries != state.entries,
            )
        }
    }

    fun updateLevel(slot: Int, level: Int) {
        val max = if (_uiState.value.isCheatMode) CHEAT_LEVEL_MAX else NORMAL_LEVEL_MAX
        updateEntry(slot) { it.copy(level = clampToRange(level, max)) }
    }

    fun updateAttackLevel(slot: Int, attackLevel: Int) {
        updateEntry(slot) { it.copy(attackLevel = clampToRange(attackLevel, 99)) }
    }

    fun updateTechniqueLevel(slot: Int, techniqueLevel: Int) {
        updateEntry(slot) { it.copy(techniqueLevel = clampToRange(techniqueLevel, 99)) }
    }

    fun updateSoultimateLevel(slot: Int, soultimateLevel: Int) {
        updateEntry(slot) { it.copy(soultimateLevel = clampToRange(soultimateLevel, 99)) }
    }

    fun updateAttitude(slot: Int, attitudeId: Int) {
        updateEntry(slot) { entry ->
            entry.copy(attitudeId = clampToRange(attitudeId, 255))
        }
    }

    fun updateYokai(slot: Int, yokaiId: Long) {
        updateEntry(slot) { entry ->
            val detail = masterData.detailById[yokaiId]
            entry.copy(
                id = yokaiId,
                name = masterData.nameById[yokaiId] ?: entry.name,
                baseStats = detail?.baseStats,
                growPattern = detail?.growPattern,
                yokaiClass = detail?.yokaiClass,
            )
        }
    }

    fun updateMajimeCorrection(slot: Int, correction: Int) {
        updateEntry(slot) { entry ->
            entry.copy(majimeCorrection = clampToRange(correction, 255))
        }
    }

    fun setStateFlag(slot: Int, mask: Int, enabled: Boolean) {
        updateEntry(slot) { entry ->
            val current = entry.stateFlags and 0xFF
            val normalizedMask = mask and 0xFF
            val updated = if (enabled) {
                current or normalizedMask
            } else {
                current and normalizedMask.inv()
            }
            entry.copy(stateFlags = updated and 0xFF)
        }
    }

    fun updateStat(slot: Int, group: StatGroup, index: Int, value: Int) {
        val isCheatMode = _uiState.value.isCheatMode
        updateEntry(slot) { entry ->
            when (group) {
                StatGroup.IVA -> {
                    if (isCheatMode) {
                        val updated = applyStatUpdate(
                            stat = entry.iva,
                            index = index,
                            requested = value,
                            cellMin = SIGNED_STAT_MIN,
                            cellMax = SIGNED_STAT_MAX,
                            totalMax = null,
                        )
                        return@updateEntry entry.copy(iva = updated)
                    }

                    val editableMask = ivaEditableMask(entry.yokaiClass)
                    val masked = applyIvaMask(entry.iva, editableMask)
                    if (!editableMask.getOrElse(index) { false }) {
                        return@updateEntry entry.copy(iva = masked)
                    }
                    val updated = applyStatUpdate(
                        stat = masked,
                        index = index,
                        requested = value,
                        cellMax = YokaiStatRules.ivaCellMax(entry.yokaiClass),
                        totalMax = YokaiStatRules.IVA_TOTAL_MAX,
                    )
                    entry.copy(iva = applyIvaMask(updated, editableMask))
                }

                StatGroup.IVB1 -> {
                    val updated = if (isCheatMode) {
                        applyStatUpdate(
                            stat = entry.ivb1,
                            index = index,
                            requested = value,
                            cellMax = YokaiStatRules.PACKED_IVB_CELL_MAX,
                            totalMax = null,
                        )
                    } else {
                        YokaiStatRules.updateIvb1(entry.ivb1, index, value)
                    }
                    entry.copy(ivb1 = updated)
                }

                StatGroup.IVB2 -> {
                    val updated = applyStatUpdate(
                        stat = entry.ivb2,
                        index = index,
                        requested = value,
                        cellMax = YokaiStatRules.PACKED_IVB_CELL_MAX,
                        totalMax = null,
                    )
                    entry.copy(ivb2 = updated)
                }

                StatGroup.CB -> {
                    val updated = applyStatUpdate(
                        stat = entry.cb,
                        index = index,
                        requested = value,
                        cellMin = if (isCheatMode) SIGNED_STAT_MIN else 0,
                        cellMax = SIGNED_STAT_MAX,
                        totalMax = if (isCheatMode) null else NORMAL_CB_TOTAL_MAX,
                    )
                    entry.copy(cb = updated)
                }
            }
        }
    }

    fun updatePlayHours(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = value.coerceAtLeast(0)
            state.copy(
                playHours = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.playHours,
            )
        }
    }

    fun updatePlayMinutes(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = value.coerceIn(0, 59)
            state.copy(
                playMinutes = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.playMinutes,
            )
        }
    }

    fun updateMoney(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = value.coerceIn(0, SaveInfoCodec.MONEY_MAX)
            state.copy(
                money = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.money,
            )
        }
    }

    fun updatePlayerName(value: String) {
        if (isFileOperationBusy()) return
        val truncated = SaveInfoCodec.truncatePlayerName(value)
        val limited = truncated == value
        _uiState.update { state ->
            state.copy(
                playerName = truncated,
                playerNameError = if (limited) null else "プレイヤー名はUTF-8で最大23バイトです",
                hasUnsavedChanges = state.hasUnsavedChanges || truncated != state.playerName,
            )
        }
    }

    fun updateSaveYear(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state -> state.withSaveYear(value.coerceIn(0, 9999)) }
    }

    fun updateSaveMonth(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state -> state.withSaveMonth(value.coerceIn(1, 12)) }
    }

    fun updateSaveDay(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state -> state.withSaveDay(value.coerceIn(1, 31)) }
    }

    fun updateSaveHour(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state -> state.withSaveHour(value.coerceIn(0, 23)) }
    }

    fun updateSaveMinute(value: Int) {
        if (isFileOperationBusy()) return
        _uiState.update { state -> state.withSaveMinute(value.coerceIn(0, 59)) }
    }

    private fun updateEntry(slot: Int, updater: (YokaiEntry) -> YokaiEntry) {
        if (isFileOperationBusy()) return
        _uiState.update { state ->
            val updated = state.entries.map { if (it.slot == slot) updater(it) else it }
            state.copy(
                entries = updated,
                hasUnsavedChanges = state.hasUnsavedChanges || updated != state.entries,
            )
        }
    }

    private fun clampToRange(value: Int, max: Int): Int {
        return when {
            value < 0 -> 0
            value > max -> max
            else -> value
        }
    }

    private fun isFileOperationBusy(): Boolean {
        return _uiState.value.let {
            it.loading ||
                it.saving ||
                it.backupsLoading ||
                it.backupsCreating ||
                it.backupsRestoring
        }
    }

    private fun applyStatUpdate(
        stat: Stat5,
        index: Int,
        requested: Int,
        cellMin: Int = 0,
        cellMax: Int,
        totalMax: Int?,
    ): Stat5 {
        if (index !in 0..4) return stat
        val clampedRequested = requested.coerceIn(cellMin, cellMax)
        if (totalMax == null) return stat.update(index, clampedRequested)

        val currentValues = stat.values()
        val otherTotal = currentValues
            .filterIndexed { i, _ -> i != index }
            .sum()
        val allowed = (totalMax - otherTotal).coerceIn(0, cellMax)
        return stat.update(index, clampedRequested.coerceAtMost(allowed))
    }

    private fun normalizeForNormalMode(entry: YokaiEntry): YokaiEntry {
        val normalizedIva = YokaiStatRules.normalizeIva(entry.iva, entry.yokaiClass)
        val normalizedIvb1 = YokaiStatRules.normalizeIvb1(entry.ivb1)
        val normalizedIvb2 = normalizeStatForNormal(
            entry.ivb2,
            YokaiStatRules.PACKED_IVB_CELL_MAX,
            totalMax = null,
        )
        val normalizedCb = normalizeStatForNormal(entry.cb, SIGNED_STAT_MAX, NORMAL_CB_TOTAL_MAX)

        return entry.copy(
            level = clampToRange(entry.level, NORMAL_LEVEL_MAX),
            iva = normalizedIva,
            ivb1 = normalizedIvb1,
            ivb2 = normalizedIvb2,
            cb = normalizedCb,
        )
    }

    private fun normalizeStatForNormal(stat: Stat5, cellMax: Int, totalMax: Int?): Stat5 {
        val values = stat.values().map { clampToRange(it, cellMax) }
        if (totalMax == null) {
            return statFromValues(values)
        }

        var remaining = totalMax
        val normalized = values.map { value ->
            val allowed = value.coerceAtMost(remaining)
            remaining -= allowed
            allowed
        }
        return statFromValues(normalized)
    }

    private fun statFromValues(values: List<Int>): Stat5 {
        return Stat5(
            hp = values.getOrElse(0) { 0 },
            power = values.getOrElse(1) { 0 },
            spirit = values.getOrElse(2) { 0 },
            defense = values.getOrElse(3) { 0 },
            speed = values.getOrElse(4) { 0 },
        )
    }

    private fun ivaEditableMask(yokaiClass: Int?): List<Boolean> {
        return YokaiStatRules.ivaEditableMask(yokaiClass)
    }

    private fun applyIvaMask(stat: Stat5, editableMask: List<Boolean>): Stat5 {
        val masked = stat.values().mapIndexed { index, value ->
            if (editableMask.getOrElse(index) { false }) value else 0
        }
        return statFromValues(masked)
    }

    private fun buildLoadedData(
        decoded: MainBinDecoded,
        sectionName: String,
        path: String,
    ): LoadedData {
        val section = decoded.sections[sectionName] ?: error("$sectionName が見つかりません")
        val headSection = decoded.sections["head.yw"] ?: error("head.yw が見つかりません")
        val entries = parser.parse(section.decryptedData)
        val domains = parseSaveDomains(section.decryptedData)
        val saveInfo = SaveInfoCodec.parse(
            section.decryptedData,
            headSection.decryptedData,
            sectionName,
        )
        return LoadedData(
            decoded = decoded,
            entries = entries,
            domains = domains,
            saveInfo = saveInfo,
            startupSlots = buildStartupSlots(decoded),
            backupItems = gateway.listManagedBackups(path),
        )
    }

    private fun applyLoadedData(loadedData: LoadedData, message: String) {
        _uiState.update {
            it.copy(
                loading = false,
                saving = false,
                backupsRestoring = false,
                loaded = true,
                entries = loadedData.entries,
                inventoryItems = loadedData.domains.inventoryItems,
                partyMembers = loadedData.domains.partyMembers,
                equipmentItems = loadedData.domains.equipmentItems,
                keyItems = loadedData.domains.keyItems,
                gashaStates = loadedData.domains.gashaStates,
                gashaPrizeEntries = saveDomainMasterData.gashaPrizeEntries,
                sasuraiResidents = loadedData.domains.sasuraiResidents,
                dailySystems = loadedData.domains.dailySystems,
                encyclopediaEntries = loadedData.domains.encyclopediaEntries,
                sasuraiEncounterOptions = saveDomainMasterData.sasuraiEncounterOptions,
                itemNames = saveDomainMasterData.itemNames,
                equipmentNames = saveDomainMasterData.equipmentNames,
                keyItemNames = saveDomainMasterData.keyItemNames,
                itemKindOptions = buildItemKindOptions(saveDomainMasterData.itemNames),
                equipmentKindOptions = buildItemKindOptions(saveDomainMasterData.equipmentNames),
                safeItemQuantityCeilings = safeQuantityCeilings(loadedData.domains.inventoryItems),
                attitudes = masterData.attitudes,
                expandedYokaiSlot = null,
                selectedSlot = loadedData.entries.firstOrNull()?.slot,
                startupSaveSlots = loadedData.startupSlots,
                backupItems = loadedData.backupItems,
                playHours = loadedData.saveInfo.playHours,
                playMinutes = loadedData.saveInfo.playMinutes,
                money = loadedData.saveInfo.money,
                playerName = loadedData.saveInfo.playerName,
                playerNameError = null,
                saveYear = loadedData.saveInfo.saveYear,
                saveMonth = loadedData.saveInfo.saveMonth,
                saveDay = loadedData.saveInfo.saveDay,
                saveHour = loadedData.saveInfo.saveHour,
                saveMinute = loadedData.saveInfo.saveMinute,
                message = message,
                hasUnsavedChanges = false,
            )
        }
    }

    private fun EditorUiState.withSaveYear(value: Int) = copy(
        saveYear = value,
        hasUnsavedChanges = hasUnsavedChanges || value != saveYear,
    )

    private fun EditorUiState.withSaveMonth(value: Int) = copy(
        saveMonth = value,
        hasUnsavedChanges = hasUnsavedChanges || value != saveMonth,
    )

    private fun EditorUiState.withSaveDay(value: Int) = copy(
        saveDay = value,
        hasUnsavedChanges = hasUnsavedChanges || value != saveDay,
    )

    private fun EditorUiState.withSaveHour(value: Int) = copy(
        saveHour = value,
        hasUnsavedChanges = hasUnsavedChanges || value != saveHour,
    )

    private fun EditorUiState.withSaveMinute(value: Int) = copy(
        saveMinute = value,
        hasUnsavedChanges = hasUnsavedChanges || value != saveMinute,
    )

    private fun buildYokaiOptions(data: YokaiMasterData): List<YokaiOption> {
        return data.nameById
            .map { (id, name) -> YokaiOption(id = id, name = name) }
    }

    private fun buildItemKindOptions(names: Map<Long, String>): List<ItemKindOption> {
        return names.map { (id, name) -> ItemKindOption(id = id, name = name) }
            .sortedWith(compareBy<ItemKindOption> { it.name }.thenBy { it.id })
    }

    private fun readUInt32LeFromRaw(raw: ByteArray, offset: Int): Long {
        if (offset < 0 || offset + 4 > raw.size) return -1L
        return (raw[offset].toLong() and 0xffL) or
            ((raw[offset + 1].toLong() and 0xffL) shl 8) or
            ((raw[offset + 2].toLong() and 0xffL) shl 16) or
            ((raw[offset + 3].toLong() and 0xffL) shl 24)
    }

    private fun parseSaveDomains(gameData: ByteArray): SaveDomains {
        val inventory = inventoryCodec.decode(gameData)
        val entries = parser.parse(gameData)
        return SaveDomains(
            inventoryItems = inventory.items,
            partyMembers = buildPartyMembers(gameData, entries),
            equipmentItems = inventory.equipment,
            keyItems = inventory.keyItems,
            gashaStates = gashaCodec.decode(gameData),
            sasuraiResidents = sasuraiCodec.decode(gameData),
            dailySystems = dailySystemCodec.decode(gameData),
            encyclopediaEntries = encyclopediaCodec.decode(gameData, masterData),
        )
    }

    private fun buildPartyMembers(gameData: ByteArray, entries: List<YokaiEntry>): List<PartyMemberEntry> {
        return partyCodec.decode(gameData, entries)
    }

    private fun refreshPartyMembers(
        partyMembers: List<PartyMemberEntry>,
        entries: List<YokaiEntry>,
    ): List<PartyMemberEntry> {
        val entriesByHandle = entries.associateBy { it.handle }
        return partyMembers.map { member ->
            val entry = entriesByHandle[member.yokaiHandle]
            if (entry == null) {
                member
            } else {
                PartyMemberEntry(
                    position = member.position,
                    yokaiHandle = entry.handle,
                    yokaiSlot = entry.slot,
                    yokaiName = entry.name,
                )
            }
        }
    }

    private fun refreshEncyclopediaEntries(
        entries: List<YokaiEncyclopediaEntry>,
    ): List<YokaiEncyclopediaEntry> {
        return entries.mapNotNull { entry ->
            val name = masterData.nameById[entry.id] ?: return@mapNotNull null
            val number = masterData.numberById[entry.id] ?: return@mapNotNull null
            entry.copy(name = name, number = number)
        }.sortedBy { it.number }
    }

    private fun normalizePartyMembers(
        partyMembers: List<PartyMemberEntry>,
        entries: List<YokaiEntry>,
    ): List<PartyMemberEntry> {
        val membersByPosition = partyMembers.associateBy { it.position }
        return (0 until PartyCodec.PARTY_SIZE).map { position ->
            val member = membersByPosition[position]
            val entry = member?.let { current ->
                entries.firstOrNull { it.handle == current.yokaiHandle }
            }
            when {
                entry != null -> partyMemberFromEntry(position, entry)
                member != null -> member
                else -> PartyMemberEntry(position, 0L, null, "未設定")
            }
        }
    }

    private fun partyMemberFromEntry(position: Int, entry: YokaiEntry): PartyMemberEntry {
        return PartyMemberEntry(
            position = position,
            yokaiHandle = entry.handle,
            yokaiSlot = entry.slot,
            yokaiName = entry.name,
        )
    }

    private fun safeQuantityCeilings(items: List<InventoryItemEntry>): Map<Int, Int> {
        return items.asSequence().filter { it.isUsed }.associate { it.index to 99 }
    }

    private fun buildStartupSlots(decoded: MainBinDecoded): List<SaveSlotCard> {
        return DEFAULT_STARTUP_SLOTS.map { base ->
            val section = decoded.sections[base.sectionName]
            if (section == null) {
                base.copy(
                    hasData = false,
                    displayName = "データがありません",
                    playTimeText = "データがありません",
                    saveDateText = "データがありません",
                    yokaiCount = null,
                )
            } else {
                val entries = parser.parse(section.decryptedData)
                val headData = decoded.sections["head.yw"]?.decryptedData
                val saveInfo = headData?.let { SaveInfoCodec.parse(section.decryptedData, it, base.sectionName) }
                val playTimeText = saveInfo?.let { "%d時間%02d分".format(it.playHours, it.playMinutes) }
                    ?: "未解析"
                val saveDateText = saveInfo?.let {
                    "%04d/%02d/%02d %02d:%02d".format(
                        it.saveYear,
                        it.saveMonth,
                        it.saveDay,
                        it.saveHour,
                        it.saveMinute,
                    )
                } ?: "未解析"
                base.copy(
                    hasData = true,
                    displayName = saveInfo?.playerName?.ifBlank { null },
                    playTimeText = playTimeText,
                    saveDateText = saveDateText,
                    yokaiCount = entries.size,
                )
            }
        }
    }
}

private data class LoadedData(
    val decoded: MainBinDecoded,
    val entries: List<YokaiEntry>,
    val domains: SaveDomains,
    val saveInfo: SaveInfo,
    val startupSlots: List<SaveSlotCard>,
    val backupItems: List<MainBinBackupInfo>,
)

private data class SaveDomains(
    val inventoryItems: List<InventoryItemEntry>,
    val partyMembers: List<PartyMemberEntry>,
    val equipmentItems: List<EquipmentEntry>,
    val keyItems: List<KeyItemEntry>,
    val gashaStates: List<GashaStateEntry>,
    val sasuraiResidents: List<SasuraiResident>,
    val dailySystems: DailySystemState,
    val encyclopediaEntries: List<YokaiEncyclopediaEntry>,
)

private data class StartupLoadData(
    val decoded: MainBinDecoded,
    val startupSlots: List<SaveSlotCard>,
    val selectedInfo: SaveInfo?,
)
