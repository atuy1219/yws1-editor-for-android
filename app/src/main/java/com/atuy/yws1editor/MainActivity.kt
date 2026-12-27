package com.atuy.yws1editor

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import com.atuy.yws1editor.ui.theme.YwEditorTheme
import com.atuy.yws1editor.shizuku.ShizukuFileServiceClient
import com.atuy.yws1editor.yokai.MainBinBackupInfo
import com.atuy.yws1editor.yokai.InventoryCodec
import com.atuy.yws1editor.yokai.InventoryItemEntry
import com.atuy.yws1editor.yokai.PartyMemberEntry
import com.atuy.yws1editor.yokai.EquipmentEntry
import com.atuy.yws1editor.yokai.KeyItemEntry
import com.atuy.yws1editor.yokai.GashaStateEntry
import com.atuy.yws1editor.yokai.GashaStateCodec
import com.atuy.yws1editor.yokai.GashaPredictor
import com.atuy.yws1editor.yokai.GashaPrizeEntry
import com.atuy.yws1editor.yokai.DailySimpleFlag
import com.atuy.yws1editor.yokai.SasuraiCodec
import com.atuy.yws1editor.yokai.SasuraiEncounterOption
import com.atuy.yws1editor.yokai.SasuraiResident
import com.atuy.yws1editor.yokai.SaveDomainMasterLoader
import com.atuy.yws1editor.yokai.SaveInfoCodec
import com.atuy.yws1editor.yokai.ShizukuFileGateway
import com.atuy.yws1editor.yokai.Stat5
import com.atuy.yws1editor.yokai.StatGroup
import com.atuy.yws1editor.yokai.YokaiAttitude
import com.atuy.yws1editor.yokai.YokaiEncyclopediaEntry
import com.atuy.yws1editor.yokai.YokaiEntry
import com.atuy.yws1editor.yokai.YokaiMasterLoader
import com.atuy.yws1editor.yokai.YokaiParser
import com.atuy.yws1editor.yokai.YokaiStatusCalculator
import com.atuy.yws1editor.yokai.YokaiStatRules
import com.atuy.yws1editor.yokai.yokaiClassLabel
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.io.File
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val gateway = ShizukuFileGateway()
    private val mainBinPath: String by lazy {
        val currentUserDataRoot = requireNotNull(File(applicationInfo.dataDir).parentFile) {
            "現在ユーザーのデータディレクトリを解決できません"
        }
        File(currentUserDataRoot, "jp.co.level5.yws1/files/save/main.bin").path
    }

    private val requestCode = 1001
    private var shizukuGranted by mutableStateOf(false)
    private var shizukuStatusMessage by mutableStateOf("Shizukuへ接続中...")
    private var permissionRequestPending = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        requestShizukuPermissionIfNeeded()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        permissionRequestPending = false
        shizukuGranted = false
        shizukuStatusMessage = "Shizukuとの接続が切れました"
        ShizukuFileServiceClient.reset()
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode != this.requestCode) return@OnRequestPermissionResultListener
        runOnUiThread {
            permissionRequestPending = false
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                connectFileServiceIfRoot()
            } else {
                shizukuGranted = false
                shizukuStatusMessage = "Shizukuの許可が拒否されました"
            }
        }
    }

    private fun connectFileServiceIfRoot() {
        val uid = gateway.serverUid()
        if (uid != 0) {
            shizukuGranted = false
            shizukuStatusMessage = if (uid == 2000) {
                "ShizukuはADBモードです。このアプリの直接編集にはrootモードが必要です"
            } else {
                "Shizukuの実行権限を確認できません"
            }
            ShizukuFileServiceClient.reset()
            return
        }

        shizukuStatusMessage = "Shizukuファイルサービスへ接続中..."
        ShizukuFileServiceClient.setStateListener { ready ->
            runOnUiThread {
                shizukuGranted = ready
                shizukuStatusMessage = if (ready) "" else "Shizukuファイルサービスへ接続できません"
            }
        }
        runCatching {
            ShizukuFileServiceClient.bind(applicationContext)
        }.onFailure { error ->
            shizukuGranted = false
            shizukuStatusMessage = "Shizukuファイルサービス接続失敗: ${error.message}"
        }
    }

    private fun requestShizukuPermissionIfNeeded() {
        if (!gateway.isShizukuRunning()) {
            permissionRequestPending = false
            shizukuGranted = false
            shizukuStatusMessage = "Shizukuを起動してください"
            return
        }

        if (gateway.isPreV11()) {
            shizukuGranted = false
            shizukuStatusMessage = "このShizuku APIバージョンには対応していません"
            return
        }

        if (gateway.hasPermission()) {
            permissionRequestPending = false
            connectFileServiceIfRoot()
            return
        }
        shizukuGranted = false
        if (gateway.shouldShowRequestPermissionRationale()) {
            permissionRequestPending = false
            shizukuStatusMessage = "Shizukuアプリの認可済みアプリ画面から許可してください"
            return
        }
        if (!permissionRequestPending) {
            shizukuStatusMessage = "Shizukuの許可を待っています..."
            permissionRequestPending = gateway.requestPermission(requestCode)
            if (!permissionRequestPending) {
                shizukuStatusMessage = "Shizukuの許可要求を開始できませんでした"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        lifecycleScope.launch {
            val (masterData, saveDomainMasterData) = withContext(Dispatchers.IO) {
                YokaiMasterLoader.load(this@MainActivity) to
                    SaveDomainMasterLoader.load(this@MainActivity)
            }
            vm.setMasterData(masterData)
            vm.setSaveDomainMasterData(saveDomainMasterData)
        }
        enableEdgeToEdge()
        setContent {
            YwEditorTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppScreen(
                        modifier = Modifier.fillMaxSize(),
                        mainViewModel = vm,
                        shizukuGranted = shizukuGranted,
                        shizukuStatusMessage = shizukuStatusMessage,
                        mainBinPath = mainBinPath,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        requestShizukuPermissionIfNeeded()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        ShizukuFileServiceClient.setStateListener(null)
        super.onDestroy()
    }
}

@Composable
private fun AppScreen(
    modifier: Modifier = Modifier,
    mainViewModel: MainViewModel = viewModel(),
    shizukuGranted: Boolean,
    shizukuStatusMessage: String,
    mainBinPath: String,
) {
    val state by mainViewModel.uiState.collectAsState()
    var showDiscardChangesDialog by remember { mutableStateOf(false) }
    val requestBackToStartup = {
        if (state.hasUnsavedChanges) {
            showDiscardChangesDialog = true
        } else {
            mainViewModel.backToStartup()
        }
    }

    BackHandler(enabled = state.currentScreen == AppScreen.Editor) {
        requestBackToStartup()
    }

    LaunchedEffect(state.currentScreen, shizukuGranted, state.startupSlotsLoaded) {
        if (
            state.currentScreen == AppScreen.Startup &&
            shizukuGranted &&
            !state.startupSlotsLoaded
        ) {
            mainViewModel.loadStartupSlots(mainBinPath)
        }
    }

    when (state.currentScreen) {
        AppScreen.Startup -> StartupScreen(
            slots = state.startupSaveSlots,
            selectedSection = state.selectedSection,
            shizukuGranted = shizukuGranted,
            shizukuStatusMessage = shizukuStatusMessage,
            loading = state.loading,
            message = state.message,
            onRefresh = {
                if (shizukuGranted && !state.loading) {
                    mainViewModel.loadStartupSlots(mainBinPath)
                }
            },
            onSelectSlot = { sectionName ->
                mainViewModel.openEditorForSection(mainBinPath, sectionName)
            },
            modifier = modifier,
        )

        AppScreen.Editor -> EditorScreen(
            state = state,
            shizukuGranted = shizukuGranted,
            isCheatMode = state.isCheatMode,
            onCheatModeChange = mainViewModel::setCheatMode,
            onBack = requestBackToStartup,
            onSave = { mainViewModel.save(mainBinPath) },
            onCreateBackup = { name, epochMillis ->
                mainViewModel.createBackup(mainBinPath, name, epochMillis)
            },
            onRefreshBackups = { mainViewModel.refreshBackups(mainBinPath) },
            onRestoreBackup = { backupFileName ->
                mainViewModel.restoreBackup(mainBinPath, backupFileName)
            },
            onTabSelect = mainViewModel::selectTopTab,
            onYokaiCardClick = { slot ->
                mainViewModel.select(slot)
                mainViewModel.toggleYokaiExpanded(slot)
            },
            onYokaiChange = { slot, value -> mainViewModel.updateYokai(slot, value) },
            onLevelChange = { slot, value -> mainViewModel.updateLevel(slot, value) },
            onAttitudeChange = { slot, value -> mainViewModel.updateAttitude(slot, value) },
            onAttackLevelChange = { slot, value -> mainViewModel.updateAttackLevel(slot, value) },
            onTechniqueLevelChange = { slot, value -> mainViewModel.updateTechniqueLevel(slot, value) },
            onSoultimateLevelChange = { slot, value -> mainViewModel.updateSoultimateLevel(slot, value) },
            onMajimeCorrectionChange = { slot, value -> mainViewModel.updateMajimeCorrection(slot, value) },
            onStateFlagChange = { slot, mask, enabled -> mainViewModel.setStateFlag(slot, mask, enabled) },
            onStatChange = { slot, group, index, value ->
                mainViewModel.updateStat(slot, group, index, value)
            },
            onAddYokai = mainViewModel::addYokai,
            onDeleteYokai = mainViewModel::deleteYokai,
            onItemQuantityChange = mainViewModel::updateItemQuantity,
            onItemKindChange = mainViewModel::updateItemKind,
            onAddItem = mainViewModel::addItem,
            onDeleteItem = mainViewModel::deleteItem,
            onEquipmentOwnedCountChange = mainViewModel::updateEquipmentOwnedCount,
            onEquipmentKindChange = mainViewModel::updateEquipmentKind,
            onAddEquipment = mainViewModel::addEquipment,
            onDeleteEquipment = mainViewModel::deleteEquipment,
            onAddKeyItem = mainViewModel::addKeyItem,
            onDeleteKeyItem = mainViewModel::deleteKeyItem,
            onGashaAdvance = mainViewModel::advanceGashaState,
            onGashaAdvanceToPrize = mainViewModel::advanceGashaToPrize,
            onPartyMemberChange = mainViewModel::updatePartyMember,
            onPartyMemberRemove = mainViewModel::removePartyMember,
            onSasuraiEncounterChange = mainViewModel::updateSasuraiEncounter,
            onAddSasuraiResident = mainViewModel::addSasuraiResident,
            onDeleteSasuraiResident = mainViewModel::deleteSasuraiResident,
            onDailyBattleChange = mainViewModel::updateDailyBattle,
            onSetAllDailyBattles = mainViewModel::setAllDailyBattles,
            onResetDailyGasha = mainViewModel::resetDailyGasha,
            onResetDailySasurai = mainViewModel::resetDailySasurai,
            onDailySimpleFlagChange = mainViewModel::updateDailySimpleFlag,
            onResetAllDailySystems = mainViewModel::resetAllDailySystems,
            onEncyclopediaMetChange = mainViewModel::updateEncyclopediaMet,
            onEncyclopediaOwnedChange = mainViewModel::updateEncyclopediaOwned,
            onEncyclopediaNewChange = mainViewModel::updateEncyclopediaNew,
            onSyncEncyclopediaFromOwnedYokai = mainViewModel::syncEncyclopediaFromOwnedYokai,
            onPlayHoursChange = mainViewModel::updatePlayHours,
            onPlayMinutesChange = mainViewModel::updatePlayMinutes,
            onMoneyChange = mainViewModel::updateMoney,
            onPlayerNameChange = mainViewModel::updatePlayerName,
            onSaveYearChange = mainViewModel::updateSaveYear,
            onSaveMonthChange = mainViewModel::updateSaveMonth,
            onSaveDayChange = mainViewModel::updateSaveDay,
            onSaveHourChange = mainViewModel::updateSaveHour,
            onSaveMinuteChange = mainViewModel::updateSaveMinute,
            yokaiOptions = state.yokaiOptions,
            modifier = modifier,
        )
    }

    if (showDiscardChangesDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardChangesDialog = false },
            title = { Text("編集内容を破棄しますか？") },
            text = { Text("保存していない変更があります。最初の画面に戻ると変更内容は失われます。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardChangesDialog = false
                        mainViewModel.backToStartup()
                    },
                ) {
                    Text("破棄して戻る")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardChangesDialog = false }) {
                    Text("キャンセル")
                }
            },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun StartupScreen(
    slots: List<SaveSlotCard>,
    selectedSection: String,
    shizukuGranted: Boolean,
    shizukuStatusMessage: String,
    loading: Boolean,
    message: String,
    onRefresh: () -> Unit,
    onSelectSlot: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    PullToRefreshBox(
        isRefreshing = loading,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "セーブデータ",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "編集するスロットを選択してください",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                color = if (shizukuGranted) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                contentColor = if (shizukuGranted) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (shizukuGranted) "Shizuku 接続済み" else "Shizukuを確認してください",
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!shizukuGranted) {
                        Text(shizukuStatusMessage, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("下に引っ張るとセーブ情報を再読み込みできます", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (message.isNotBlank() && !loading) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            slots.forEach { slot ->
                val isSelected = slot.sectionName == selectedSection
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = shizukuGranted && !loading && slot.hasData) {
                            onSelectSlot(slot.sectionName)
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = slot.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = slot.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!slot.hasData) {
                            Text(
                                text = "データがありません",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = slot.displayName ?: "名前未設定",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "${slot.playTimeText ?: "未解析"}  •  妖怪 ${slot.yokaiCount?.toString() ?: "-"}体",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "セーブ日時  ${slot.saveDateText ?: "未解析"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isSelected) {
                            Text(
                                text = "選択中",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (loading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .width(24.dp)
                            .height(24.dp),
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("セーブ情報を読み込み中…")
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun EditorScreen(
    state: EditorUiState,
    shizukuGranted: Boolean,
    isCheatMode: Boolean,
    yokaiOptions: List<YokaiOption>,
    onCheatModeChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onCreateBackup: (String, Long) -> Unit,
    onRefreshBackups: () -> Unit,
    onRestoreBackup: (String) -> Unit,
    onTabSelect: (EditorTopTab) -> Unit,
    onYokaiCardClick: (Int) -> Unit,
    onYokaiChange: (Int, Long) -> Unit,
    onLevelChange: (Int, Int) -> Unit,
    onAttitudeChange: (Int, Int) -> Unit,
    onAttackLevelChange: (Int, Int) -> Unit,
    onTechniqueLevelChange: (Int, Int) -> Unit,
    onSoultimateLevelChange: (Int, Int) -> Unit,
    onMajimeCorrectionChange: (Int, Int) -> Unit,
    onStateFlagChange: (Int, Int, Boolean) -> Unit,
    onStatChange: (Int, StatGroup, Int, Int) -> Unit,
    onAddYokai: (Long, Int) -> Unit,
    onDeleteYokai: (Int) -> Unit,
    onItemQuantityChange: (Int, Int) -> Unit,
    onItemKindChange: (Int, Long) -> Unit,
    onAddItem: (Long, Int) -> Unit,
    onDeleteItem: (Int) -> Unit,
    onEquipmentOwnedCountChange: (Int, Int) -> Unit,
    onEquipmentKindChange: (Int, Long) -> Unit,
    onAddEquipment: (Long, Int) -> Unit,
    onDeleteEquipment: (Int) -> Unit,
    onAddKeyItem: (Long) -> Unit,
    onDeleteKeyItem: (Int) -> Unit,
    onGashaAdvance: (Int) -> Unit,
    onGashaAdvanceToPrize: (Int, Long) -> Unit,
    onPartyMemberChange: (Int, Long) -> Unit,
    onPartyMemberRemove: (Int) -> Unit,
    onSasuraiEncounterChange: (Int, Long) -> Unit,
    onAddSasuraiResident: (Long, String) -> Unit,
    onDeleteSasuraiResident: (Int) -> Unit,
    onDailyBattleChange: (Int, Boolean) -> Unit,
    onSetAllDailyBattles: (Boolean) -> Unit,
    onResetDailyGasha: () -> Unit,
    onResetDailySasurai: () -> Unit,
    onDailySimpleFlagChange: (DailySimpleFlag, Boolean) -> Unit,
    onResetAllDailySystems: () -> Unit,
    onEncyclopediaMetChange: (Long, Boolean) -> Unit,
    onEncyclopediaOwnedChange: (Long, Boolean) -> Unit,
    onEncyclopediaNewChange: (Long, Boolean) -> Unit,
    onSyncEncyclopediaFromOwnedYokai: () -> Unit,
    onPlayHoursChange: (Int) -> Unit,
    onPlayMinutesChange: (Int) -> Unit,
    onMoneyChange: (Int) -> Unit,
    onPlayerNameChange: (String) -> Unit,
    onSaveYearChange: (Int) -> Unit,
    onSaveMonthChange: (Int) -> Unit,
    onSaveDayChange: (Int) -> Unit,
    onSaveHourChange: (Int) -> Unit,
    onSaveMinuteChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showCreateBackupDialog = remember { mutableStateOf(false) }
    val showBackupListDialog = remember { mutableStateOf(false) }
    val restoreTarget = remember { mutableStateOf<MainBinBackupInfo?>(null) }
    var topChromeOffsetPx by remember { mutableStateOf(0f) }
    var topChromeHeightPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val fileOperationBusy = state.loading ||
        state.saving ||
        state.backupsLoading ||
        state.backupsCreating ||
        state.backupsRestoring

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (topChromeHeightPx <= 0f) return Offset.Zero

                val previousOffset = topChromeOffsetPx
                val nextOffset = (previousOffset + available.y).coerceIn(-topChromeHeightPx, 0f)
                topChromeOffsetPx = nextOffset

                // Consume only the distance used by header motion so content doesn't scroll in parallel.
                val consumedY = nextOffset - previousOffset
                return Offset(x = 0f, y = consumedY)
            }
        }
    }

    val tabs = EditorTopTab.entries
    val pagerState = rememberPagerState(
        initialPage = state.selectedTopTab.ordinal,
        pageCount = { tabs.size },
    )
    val latestSelectedTab by rememberUpdatedState(state.selectedTopTab)
    val latestOnTabSelect by rememberUpdatedState(onTabSelect)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.currentPage }
            .distinctUntilChanged()
            .collect { (isScrolling, currentPage) ->
                if (!isScrolling) {
                    val tab = tabs[currentPage]
                    if (latestSelectedTab != tab) {
                        latestOnTabSelect(tab)
                    }
                }
            }
    }

    LaunchedEffect(pagerState.currentPage) {
        topChromeOffsetPx = 0f
    }

    LaunchedEffect(state.selectedTopTab) {
        topChromeOffsetPx = 0f
        val targetPage = state.selectedTopTab.ordinal
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    val topChromeVisibleHeightDp = with(density) {
        (topChromeHeightPx + topChromeOffsetPx).coerceAtLeast(0f).toDp()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            Spacer(modifier = Modifier.height(topChromeVisibleHeightDp))

            if (state.message.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (fileOperationBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .width(20.dp)
                                    .height(20.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(text = state.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                when (tabs[page]) {
                    EditorTopTab.Yokai -> YokaiTabContent(
                        entries = state.entries,
                        expandedSlot = state.expandedYokaiSlot,
                        yokaiOptions = yokaiOptions,
                        attitudes = state.attitudes,
                        isCheatMode = isCheatMode,
                        enabled = !fileOperationBusy,
                        onCheatModeChange = onCheatModeChange,
                        levelInputMax = if (isCheatMode) 255 else 99,
                        ivaInputMin = if (isCheatMode) -128 else 0,
                        ivaInputMax = if (isCheatMode) 127 else 8,
                        cbInputMin = if (isCheatMode) -128 else 0,
                        cbInputMax = if (isCheatMode) 127 else 20,
                        onCardClick = onYokaiCardClick,
                        onAddYokai = onAddYokai,
                        onDeleteYokai = onDeleteYokai,
                        onYokaiChange = onYokaiChange,
                        onLevelChange = onLevelChange,
                        onAttitudeChange = onAttitudeChange,
                        onAttackLevelChange = onAttackLevelChange,
                        onTechniqueLevelChange = onTechniqueLevelChange,
                        onSoultimateLevelChange = onSoultimateLevelChange,
                        onMajimeCorrectionChange = onMajimeCorrectionChange,
                        onStateFlagChange = onStateFlagChange,
                        onStatChange = onStatChange,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Info -> SaveInfoEditorSection(
                        playHours = state.playHours,
                        playMinutes = state.playMinutes,
                        money = state.money,
                        playerName = state.playerName,
                        playerNameError = state.playerNameError,
                        saveYear = state.saveYear,
                        saveMonth = state.saveMonth,
                        saveDay = state.saveDay,
                        saveHour = state.saveHour,
                        saveMinute = state.saveMinute,
                        onPlayHoursChange = onPlayHoursChange,
                        onPlayMinutesChange = onPlayMinutesChange,
                        onMoneyChange = onMoneyChange,
                        onPlayerNameChange = onPlayerNameChange,
                        onSaveYearChange = onSaveYearChange,
                        onSaveMonthChange = onSaveMonthChange,
                        onSaveDayChange = onSaveDayChange,
                        onSaveHourChange = onSaveHourChange,
                        onSaveMinuteChange = onSaveMinuteChange,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                    )

                    EditorTopTab.Item -> ItemTabContent(
                        entries = state.inventoryItems,
                        names = state.itemNames,
                        options = state.itemKindOptions,
                        enabled = !fileOperationBusy,
                        onQuantityChange = onItemQuantityChange,
                        onKindChange = onItemKindChange,
                        onAdd = onAddItem,
                        onDelete = onDeleteItem,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Equipment -> EquipmentTabContent(
                        entries = state.equipmentItems,
                        names = state.equipmentNames,
                        options = state.equipmentKindOptions,
                        enabled = !fileOperationBusy,
                        onKindChange = onEquipmentKindChange,
                        onOwnedCountChange = onEquipmentOwnedCountChange,
                        onAdd = onAddEquipment,
                        onDelete = onDeleteEquipment,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.KeyItem -> KeyItemTabContent(
                        entries = state.keyItems,
                        names = state.keyItemNames,
                        enabled = !fileOperationBusy,
                        onAdd = onAddKeyItem,
                        onDelete = onDeleteKeyItem,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Gasha -> GashaTabContent(
                        entries = state.gashaStates,
                        prizeEntries = state.gashaPrizeEntries,
                        enabled = !fileOperationBusy,
                        onAdvance = onGashaAdvance,
                        onAdvanceToPrize = onGashaAdvanceToPrize,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Sasurai -> SasuraiTabContent(
                        residents = state.sasuraiResidents,
                        encounterOptions = state.sasuraiEncounterOptions,
                        yokaiNames = yokaiOptions.associate { it.id to it.name },
                        enabled = !fileOperationBusy,
                        onEncounterChange = onSasuraiEncounterChange,
                        onAddResident = onAddSasuraiResident,
                        onDeleteResident = onDeleteSasuraiResident,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Daily -> DailySystemsTabContent(
                        state = state.dailySystems,
                        enabled = !fileOperationBusy,
                        onBattleChange = onDailyBattleChange,
                        onSetAllBattles = onSetAllDailyBattles,
                        onResetGasha = onResetDailyGasha,
                        onResetSasurai = onResetDailySasurai,
                        onSimpleFlagChange = onDailySimpleFlagChange,
                        onResetAll = onResetAllDailySystems,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Encyclopedia -> EncyclopediaTabContent(
                        entries = state.encyclopediaEntries,
                        enabled = !fileOperationBusy,
                        onMetChange = onEncyclopediaMetChange,
                        onOwnedChange = onEncyclopediaOwnedChange,
                        onNewChange = onEncyclopediaNewChange,
                        onSyncFromOwnedYokai = onSyncEncyclopediaFromOwnedYokai,
                        modifier = Modifier.fillMaxSize(),
                    )

                    EditorTopTab.Party -> PartyTabContent(
                        members = state.partyMembers,
                        entries = state.entries,
                        enabled = !fileOperationBusy,
                        onMemberChange = onPartyMemberChange,
                        onMemberRemove = onPartyMemberRemove,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .onSizeChanged { size ->
                    topChromeHeightPx = size.height.toFloat()
                    topChromeOffsetPx = topChromeOffsetPx.coerceIn(-topChromeHeightPx, 0f)
                }
                .offset { androidx.compose.ui.unit.IntOffset(0, topChromeOffsetPx.roundToInt()) },
        ) {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = sectionDisplayName(state.selectedSection),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (state.hasUnsavedChanges) "未保存の変更があります" else "保存済み",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.hasUnsavedChanges) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { showCreateBackupDialog.value = true },
                        enabled = shizukuGranted && state.loaded && !fileOperationBusy,
                    ) {
                        Text("バックアップ")
                    }
                    TextButton(
                        onClick = {
                            onRefreshBackups()
                            showBackupListDialog.value = true
                        },
                        enabled = shizukuGranted && state.loaded && !fileOperationBusy,
                    ) {
                        Text("リストア")
                    }
                    TextButton(
                        onClick = onSave,
                        enabled = shizukuGranted && state.loaded && !fileOperationBusy,
                    ) {
                        Icon(imageVector = Icons.Filled.Save, contentDescription = "保存")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("保存")
                    }
                },
            )

            PrimaryScrollableTabRow(
                selectedTabIndex = pagerState.currentPage,
                edgePadding = 8.dp,
            ) {
                tabs.forEachIndexed { index, tab ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = { onTabSelect(tab) },
                        text = { Text(tab.label) },
                    )
                }
            }
        }
    }

    if (showCreateBackupDialog.value) {
        CreateBackupDialog(
            creating = state.backupsCreating,
            onDismiss = { showCreateBackupDialog.value = false },
            onConfirm = { name, epochMillis ->
                onCreateBackup(name, epochMillis)
                showCreateBackupDialog.value = false
            },
        )
    }

    if (showBackupListDialog.value) {
        BackupListDialog(
            backupItems = state.backupItems,
            loading = state.backupsLoading,
            restoring = state.backupsRestoring,
            onDismiss = { showBackupListDialog.value = false },
            onRefresh = onRefreshBackups,
            onRequestRestore = { restoreTarget.value = it },
        )
    }

    val target = restoreTarget.value
    if (target != null) {
        AlertDialog(
            onDismissRequest = { restoreTarget.value = null },
            title = { Text("バックアップを復元") },
            text = { Text("${target.displayName} (${formatDateTime(target.backupEpochMillis)}) を復元します。現在の main.bin は上書きされます。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRestoreBackup(target.fileName)
                        restoreTarget.value = null
                        showBackupListDialog.value = false
                    },
                    enabled = !state.backupsRestoring,
                ) {
                    Text("復元")
                }
            },
            dismissButton = {
                TextButton(onClick = { restoreTarget.value = null }) {
                    Text("キャンセル")
                }
            },
        )
    }
}

@Composable
private fun SaveInfoEditorSection(
    playHours: Int,
    playMinutes: Int,
    money: Int,
    playerName: String,
    playerNameError: String?,
    saveYear: Int,
    saveMonth: Int,
    saveDay: Int,
    saveHour: Int,
    saveMinute: Int,
    onPlayHoursChange: (Int) -> Unit,
    onPlayMinutesChange: (Int) -> Unit,
    onMoneyChange: (Int) -> Unit,
    onPlayerNameChange: (String) -> Unit,
    onSaveYearChange: (Int) -> Unit,
    onSaveMonthChange: (Int) -> Unit,
    onSaveDayChange: (Int) -> Unit,
    onSaveHourChange: (Int) -> Unit,
    onSaveMinuteChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("セーブ情報", fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("プレイ時間")
                    CompactNumberField(
                        value = playHours,
                        max = 999_999,
                        modifier = Modifier.width(100.dp),
                        onValueChange = onPlayHoursChange,
                    )
                    Text("時間")
                    CompactNumberField(
                        value = playMinutes,
                        max = 59,
                        modifier = Modifier.width(84.dp),
                        onValueChange = onPlayMinutesChange,
                    )
                    Text("分")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("所持金")
                    CompactNumberField(
                        value = money,
                        max = SaveInfoCodec.MONEY_MAX,
                        modifier = Modifier.width(140.dp),
                        onValueChange = onMoneyChange,
                    )
                    Text("円")
                }

                val nameBytes = playerName.toByteArray(Charsets.UTF_8).size
                OutlinedTextField(
                    value = playerName,
                    onValueChange = onPlayerNameChange,
                    singleLine = true,
                    label = { Text("プレイヤー名") },
                    isError = playerNameError != null,
                    supportingText = {
                        Text(playerNameError ?: "UTF-8 ${nameBytes}/23 バイト")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("セーブ日時")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactNumberField(
                        value = saveYear,
                        max = 9999,
                        modifier = Modifier.width(100.dp),
                        onValueChange = onSaveYearChange,
                    )
                    Text("年")
                    CompactNumberField(
                        value = saveMonth,
                        max = 12,
                        modifier = Modifier.width(72.dp),
                        onValueChange = onSaveMonthChange,
                    )
                    Text("月")
                    CompactNumberField(
                        value = saveDay,
                        max = 31,
                        modifier = Modifier.width(72.dp),
                        onValueChange = onSaveDayChange,
                    )
                    Text("日")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactNumberField(
                        value = saveHour,
                        max = 23,
                        modifier = Modifier.width(84.dp),
                        onValueChange = onSaveHourChange,
                    )
                    Text("時")
                    CompactNumberField(
                        value = saveMinute,
                        max = 59,
                        modifier = Modifier.width(84.dp),
                        onValueChange = onSaveMinuteChange,
                    )
                    Text("分")
                }
            }
        }
    }
}

@Composable
private fun CreateBackupDialog(
    creating: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Long) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(formatDateForInput(System.currentTimeMillis())) }
    val dateError = remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {
            if (!creating) onDismiss()
        },
        title = { Text("バックアップ作成") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("名称") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = {
                        dateText = it
                        dateError.value = false
                    },
                    singleLine = true,
                    label = { Text("日時(yyyyMMddHHmm)") },
                    isError = dateError.value,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (dateError.value) {
                    Text("日時は yyyyMMddHHmm 形式で入力してください")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = parseDateFromInput(dateText)
                    if (parsed == null) {
                        dateError.value = true
                        return@TextButton
                    }
                    onConfirm(name, parsed)
                },
                enabled = !creating,
            ) {
                Text("作成")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !creating) {
                Text("キャンセル")
            }
        },
    )
}

@Composable
private fun BackupListDialog(
    backupItems: List<MainBinBackupInfo>,
    loading: Boolean,
    restoring: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onRequestRestore: (MainBinBackupInfo) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("バックアップ一覧") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (backupItems.isEmpty()) {
                    Text(if (loading) "読み込み中..." else "バックアップはありません")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(backupItems, key = { it.fileName }) { backup ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !restoring) { onRequestRestore(backup) },
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                ) {
                                    Text(backup.displayName, fontWeight = FontWeight.Medium)
                                    Text(formatDateTime(backup.backupEpochMillis))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh, enabled = !loading && !restoring) {
                Text("再読込")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        },
    )
}

private fun formatDateTime(epochMillis: Long?): String {
    if (epochMillis == null) return "未取得"
    val formatter = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN)
    return formatter.format(Date(epochMillis))
}

private fun sectionDisplayName(sectionName: String): String {
    return when (sectionName) {
        "game0.yw" -> "オートセーブ"
        "game1.yw" -> "にっき1"
        "game2.yw" -> "にっき2"
        "game3.yw" -> "にっき3"
        else -> sectionName.removeSuffix(".yw")
    }
}

private fun formatDateForInput(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyyMMddHHmm", Locale.JAPAN)
    return formatter.format(Date(epochMillis))
}

private fun parseDateFromInput(value: String): Long? {
    if (!Regex("^\\d{12}$").matches(value)) return null
    val formatter = SimpleDateFormat("yyyyMMddHHmm", Locale.JAPAN)
    formatter.isLenient = false
    return runCatching { formatter.parse(value)?.time }.getOrNull()
}

@Composable
private fun ItemTabContent(
    entries: List<InventoryItemEntry>,
    names: Map<Long, String>,
    options: List<ItemKindOption>,
    enabled: Boolean,
    onQuantityChange: (Int, Int) -> Unit,
    onKindChange: (Int, Long) -> Unit,
    onAdd: (Long, Int) -> Unit,
    onDelete: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val used = entries.filter { it.isUsed }
    var showAddDialog by remember { mutableStateOf(false) }
    val ownedIds = remember(used) { used.map { it.itemId }.toSet() }
    val addableOptions = remember(options, ownedIds) { options.filter { it.id !in ownedIds } }

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "所持 ${used.size}/${InventoryCodec.ITEM_COUNT}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    enabled = enabled && used.size < InventoryCodec.ITEM_COUNT && addableOptions.isNotEmpty(),
                ) {
                    Text("どうぐを追加")
                }
            }
        }
        if (used.isEmpty()) {
            item { EmptyDomainText("所持しているどうぐはありません") }
        }
        items(used, key = { it.index }) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(names[entry.itemId] ?: "ID ${formatU32(entry.itemId)}", fontWeight = FontWeight.SemiBold)
                            Text(
                                "slot ${entry.index}  •  ${formatU32(entry.itemId)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onDelete(entry.index) },
                            enabled = enabled,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text("削除")
                        }
                    }
                    ItemKindDropdown(
                        options = options,
                        selectedId = entry.itemId,
                        enabled = enabled,
                        onSelected = { onKindChange(entry.index, it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("数量")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { onQuantityChange(entry.index, entry.quantity - 1) },
                                enabled = enabled && entry.quantity > 0,
                            ) { Text("−") }
                            Text("${entry.quantity}", style = MaterialTheme.typography.titleMedium)
                            TextButton(
                                onClick = { onQuantityChange(entry.index, entry.quantity + 1) },
                                enabled = enabled && entry.quantity < 99,
                            ) { Text("＋") }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        AddItemKindDialog(
            title = "どうぐを追加",
            countLabel = "数量",
            options = addableOptions,
            maxCount = 99,
            onDismiss = { showAddDialog = false },
            onConfirm = { itemId, quantity ->
                onAdd(itemId, quantity)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun EquipmentTabContent(
    entries: List<EquipmentEntry>,
    names: Map<Long, String>,
    options: List<ItemKindOption>,
    enabled: Boolean = true,
    onKindChange: (Int, Long) -> Unit = { _, _ -> },
    onOwnedCountChange: (Int, Int) -> Unit = { _, _ -> },
    onAdd: (Long, Int) -> Unit = { _, _ -> },
    onDelete: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val used = entries.filter { it.isUsed }
    var showAddDialog by remember { mutableStateOf(false) }
    val ownedIds = remember(used) { used.map { it.itemId }.toSet() }
    val addableOptions = remember(options, ownedIds) { options.filter { it.id !in ownedIds } }

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "所持 ${used.size}/${InventoryCodec.EQUIPMENT_COUNT}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    enabled = enabled && used.size < InventoryCodec.EQUIPMENT_COUNT && addableOptions.isNotEmpty(),
                ) {
                    Text("そうびを追加")
                }
            }
        }
        if (used.isEmpty()) {
            item { EmptyDomainText("所持しているそうびはありません") }
        }
        items(used, key = { it.index }) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(names[entry.itemId] ?: "ID ${formatU32(entry.itemId)}", fontWeight = FontWeight.SemiBold)
                            Text(
                                "slot ${entry.index}  •  ${formatU32(entry.itemId)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onDelete(entry.index) },
                            enabled = enabled && entry.equippedCount == 0,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text("削除")
                        }
                    }
                    ItemKindDropdown(
                        options = options,
                        selectedId = entry.itemId,
                        enabled = enabled,
                        onSelected = { onKindChange(entry.index, it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("所持")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { onOwnedCountChange(entry.index, entry.ownedCount - 1) },
                                enabled = enabled && entry.ownedCount > entry.equippedCount,
                            ) { Text("−") }
                            Text("${entry.ownedCount}", style = MaterialTheme.typography.titleMedium)
                            TextButton(
                                onClick = { onOwnedCountChange(entry.index, entry.ownedCount + 1) },
                                enabled = enabled && entry.ownedCount < 99,
                            ) { Text("＋") }
                        }
                    }
                    Text(
                        "装備中: ${entry.equippedCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        AddItemKindDialog(
            title = "そうびを追加",
            countLabel = "所持数",
            options = addableOptions,
            maxCount = 99,
            onDismiss = { showAddDialog = false },
            onConfirm = { itemId, ownedCount ->
                onAdd(itemId, ownedCount)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun AddItemKindDialog(
    title: String,
    countLabel: String,
    options: List<ItemKindOption>,
    maxCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (Long, Int) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember(options) { mutableStateOf(options.firstOrNull()?.id) }
    var count by remember { mutableStateOf(1) }
    val normalizedQuery = query.trim().lowercase(Locale.JAPAN)
    val filtered = remember(options, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            options
        } else {
            options.filter {
                it.name.lowercase(Locale.JAPAN).contains(normalizedQuery) ||
                    formatU32(it.id).lowercase(Locale.JAPAN).contains(normalizedQuery)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("検索") },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(filtered, key = { it.id }) { option ->
                        val isSelected = option.id == selectedId
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedId = option.id },
                        ) {
                            Text(
                                text = option.name,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(countLabel)
                    CompactNumberField(
                        value = count,
                        min = 1,
                        max = maxCount,
                        modifier = Modifier.width(88.dp),
                        onValueChange = { count = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedId?.let { onConfirm(it, count) } },
                enabled = selectedId != null,
            ) {
                Text("追加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        },
    )
}

@Composable
private fun KeyItemTabContent(
    entries: List<KeyItemEntry>,
    names: Map<Long, String>,
    enabled: Boolean,
    onAdd: (Long) -> Unit,
    onDelete: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val used = entries.filter { it.isUsed }
    val ownedIds = remember(used) { used.map { it.itemId }.toSet() }
    val addableOptions = remember(names, ownedIds) {
        names.entries
            .filter { it.key !in ownedIds }
            .sortedBy { it.value }
            .map { ItemKindOption(id = it.key, name = it.value) }
    }

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Text(
                    text = "所持枠のみ追加・削除します。ストーリー進行フラグとは連動しないため、進行必須アイテムの削除には注意してください。",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "所持 ${used.size}/${InventoryCodec.KEY_ITEM_COUNT}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    enabled = enabled && used.size < InventoryCodec.KEY_ITEM_COUNT && addableOptions.isNotEmpty(),
                ) {
                    Text("だいじなものを追加")
                }
            }
        }
        if (used.isEmpty()) {
            item { EmptyDomainText("所持しているだいじなものはありません") }
        }
        items(used, key = { it.index }) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(names[entry.itemId] ?: "ID ${formatU32(entry.itemId)}", fontWeight = FontWeight.SemiBold)
                        Text(
                            "slot ${entry.index}  •  ${formatU32(entry.itemId)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { onDelete(entry.index) },
                        enabled = enabled,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("削除")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        AddKeyItemDialog(
            options = addableOptions,
            onDismiss = { showAddDialog = false },
            onConfirm = { itemId ->
                onAdd(itemId)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun AddKeyItemDialog(
    options: List<ItemKindOption>,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember(options) { mutableStateOf(options.firstOrNull()?.id) }
    val normalizedQuery = query.trim().lowercase(Locale.JAPAN)
    val filtered = remember(options, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            options
        } else {
            options.filter {
                it.name.lowercase(Locale.JAPAN).contains(normalizedQuery) ||
                    formatU32(it.id).lowercase(Locale.JAPAN).contains(normalizedQuery)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("だいじなものを追加") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("検索") },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(filtered, key = { it.id }) { option ->
                        val isSelected = option.id == selectedId
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedId = option.id },
                        ) {
                            Text(
                                text = option.name,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedId?.let(onConfirm) },
                enabled = selectedId != null,
            ) {
                Text("追加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        },
    )
}

@Composable
private fun GashaTabContent(
    entries: List<GashaStateEntry>,
    prizeEntries: List<GashaPrizeEntry>,
    enabled: Boolean,
    onAdvance: (Int) -> Unit,
    onAdvanceToPrize: (Int, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val predictor = remember(prizeEntries) { GashaPredictor(prizeEntries) }
    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Text(
                    text = "次回から5回先までの景品を予測します。stateを進めてもコイン消費や景品入手は行いません。",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (entries.isEmpty()) {
            item { EmptyDomainText("ガシャstateを読み込めませんでした") }
        }
        items(entries, key = { it.index }) { entry ->
            val info = GashaStateCodec.SLOT_INFO[entry.index]
            val slotPrizes = remember(prizeEntries, entry.index) {
                prizeEntries.filter { it.slot == entry.index }
            }
            var selectedConfigKey by remember(entry.index, slotPrizes) {
                mutableStateOf(slotPrizes.firstOrNull()?.configKey)
            }
            val predictions = remember(entry.rawEntry.toList(), prizeEntries) {
                runCatching { predictor.predict(entry, 5) }.getOrDefault(emptyList())
            }
            val rateListText = info?.rateListKey?.let { "rate ${formatU32(it)}" } ?: "rate list未確認"
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(info?.name ?: "未使用slot ${entry.index}", fontWeight = FontWeight.SemiBold)
                    Text(
                        "slot ${entry.index}  •  $rateListText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        entry.words.joinToString("  ") { formatU32(it) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (predictions.isEmpty()) {
                        Text(
                            "このslotの景品テーブルはありません",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            predictions.forEach { prediction ->
                                Text(
                                    "${prediction.drawIndex}回目: ${prediction.prize.name} " +
                                        "(${prediction.prize.prizeKind}, ${formatU32(prediction.prize.prizeId)})",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = { onAdvance(entry.index) },
                                enabled = enabled,
                            ) {
                                Text("1回進める")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GashaPrizeDropdown(
                                options = slotPrizes,
                                selectedConfigKey = selectedConfigKey,
                                enabled = enabled,
                                onSelected = { selectedConfigKey = it },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    selectedConfigKey?.let { onAdvanceToPrize(entry.index, it) }
                                },
                                enabled = enabled && selectedConfigKey != null,
                            ) {
                                Text("この景品まで")
                            }
                        }
                    }
                    info?.note?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PartyTabContent(
    members: List<PartyMemberEntry>,
    entries: List<YokaiEntry>,
    enabled: Boolean,
    onMemberChange: (Int, Long) -> Unit,
    onMemberRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val normalizedMembers = remember(members, entries) {
        val byPosition = members.associateBy { it.position }
        (0 until 6).map { position ->
            byPosition[position] ?: PartyMemberEntry(position, 0L, null, "未設定")
        }
    }

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Text(
                    text = "現在パーティ6枠にセットされている既存妖怪を切り替えます。妖怪の生成・削除は行いません。",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (members.isEmpty()) {
            item { EmptyDomainText("パーティ情報を読み込めませんでした") }
        } else {
            items(normalizedMembers, key = { it.position }) { member ->
                val currentEntry = entries.firstOrNull { it.handle == member.yokaiHandle }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("枠 ${member.position + 1}", fontWeight = FontWeight.SemiBold)
                            Text(
                                currentEntry?.let { "Slot ${it.slot} / Lv.${it.level}" }
                                    ?: if (member.yokaiHandle == 0L) "空き枠" else "未対応handle",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            currentEntry?.name ?: member.yokaiName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        PartyMemberDropdown(
                            entries = entries,
                            selectedHandle = member.yokaiHandle,
                            enabled = enabled && entries.isNotEmpty(),
                            onSelected = { onMemberChange(member.position, it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "handle ${formatU32(member.yokaiHandle)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { onMemberRemove(member.position) },
                                enabled = enabled && member.yokaiHandle != 0L,
                            ) {
                                Text("外す")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SasuraiTabContent(
    residents: List<SasuraiResident>,
    encounterOptions: List<SasuraiEncounterOption>,
    yokaiNames: Map<Long, String>,
    enabled: Boolean,
    onEncounterChange: (Int, Long) -> Unit,
    onAddResident: (Long, String) -> Unit,
    onDeleteResident: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val used = residents.filter { it.isUsed }

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "住人 ${used.size}/${SasuraiCodec.ENTRY_COUNT}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    enabled = enabled && used.size < SasuraiCodec.ENTRY_COUNT && encounterOptions.isNotEmpty(),
                ) {
                    Text("住人を追加")
                }
            }
        }
        if (used.isEmpty()) {
            item { EmptyDomainText("さすらい荘に住人はいません") }
        }
        items(used, key = { it.index }) { resident ->
            val option = encounterOptions.firstOrNull { it.encounterId == resident.encounterId }
            val representativeName = option?.representativeName
                ?: resident.yokai.getOrNull(1)?.yokaiId?.let { yokaiNames[it] }
                ?: "住人 ${resident.index + 1}"
            val yokaiLabels = resident.yokai.filter { it.yokaiId != 0L }
                .joinToString("  ") { summary ->
                    yokaiNames[summary.yokaiId] ?: "不明な妖怪(${formatU32(summary.yokaiId)})"
                }
                .ifBlank { "なし" }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(representativeName, fontWeight = FontWeight.SemiBold)
                            Text(
                                "slot ${resident.index + 1}  •  sequence ${resident.sequence}  •  state ${formatU16(resident.state)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onDeleteResident(resident.index) },
                            enabled = enabled,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text("削除")
                        }
                    }
                    SasuraiEncounterDropdown(
                        options = encounterOptions,
                        selectedEncounterId = resident.encounterId,
                        enabled = enabled,
                        onSelected = { onEncounterChange(resident.index, it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "妖怪 $yokaiLabels",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        AddSasuraiResidentDialog(
            options = encounterOptions,
            onDismiss = { showAddDialog = false },
            onConfirm = { encounterId, displayName ->
                onAddResident(encounterId, displayName)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun AddSasuraiResidentDialog(
    options: List<SasuraiEncounterOption>,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var selectedEncounterId by remember(options) { mutableStateOf(options.firstOrNull()?.encounterId) }
    val normalizedQuery = query.trim().lowercase(Locale.JAPAN)
    val filtered = remember(options, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            options
        } else {
            options.filter { opt ->
                opt.representativeName.lowercase(Locale.JAPAN).contains(normalizedQuery) ||
                    opt.yokaiNames.any { it.lowercase(Locale.JAPAN).contains(normalizedQuery) } ||
                    formatU32(opt.encounterId).lowercase(Locale.JAPAN).contains(normalizedQuery)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("さすらい荘の住人を追加") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("妖怪・エンカウント検索") },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(filtered, key = { it.encounterId }) { option ->
                        val isSelected = option.encounterId == selectedEncounterId
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedEncounterId = option.encounterId },
                        ) {
                            Text(
                                text = sasuraiEncounterLabel(option),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    singleLine = true,
                    label = { Text("表示名（空欄なら代表妖怪名）") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedEncounterId?.let { onConfirm(it, displayName) } },
                enabled = selectedEncounterId != null,
            ) {
                Text("追加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        },
    )
}

@Composable
private fun EncyclopediaTabContent(
    entries: List<YokaiEncyclopediaEntry>,
    enabled: Boolean,
    onMetChange: (Long, Boolean) -> Unit,
    onOwnedChange: (Long, Boolean) -> Unit,
    onNewChange: (Long, Boolean) -> Unit,
    onSyncFromOwnedYokai: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var onlyMissing by remember { mutableStateOf(false) }
    val normalizedQuery = query.trim().lowercase(Locale.JAPAN)
    val filtered = remember(entries, normalizedQuery, onlyMissing) {
        entries.filter { entry ->
            val matchesQuery = normalizedQuery.isBlank() ||
                entry.name.lowercase(Locale.JAPAN).contains(normalizedQuery) ||
                entry.number.toString().contains(normalizedQuery) ||
                formatU32(entry.id).lowercase(Locale.JAPAN).contains(normalizedQuery)
            matchesQuery && (!onlyMissing || !entry.owned)
        }
    }
    val metCount = entries.count { it.met }
    val ownedCount = entries.count { it.owned }
    val newCount = entries.count { it.isNew }

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "遭遇 $metCount/${entries.size}  •  所持 $ownedCount/${entries.size}  •  NEW $newCount",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        onClick = onSyncFromOwnedYokai,
                        enabled = enabled && entries.isNotEmpty(),
                    ) {
                        Text("現在の妖怪を反映")
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("検索") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = onlyMissing,
                    onCheckedChange = { onlyMissing = it },
                )
                Text("未所持のみ")
            }
        }
        if (entries.isEmpty()) {
            item { EmptyDomainText("妖怪大辞典を読み込めませんでした") }
        } else if (filtered.isEmpty()) {
            item { EmptyDomainText("表示する妖怪がありません") }
        }
        items(filtered, key = { it.id }) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(entry.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "No.${entry.number}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        formatU32(entry.id),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EncyclopediaCheckbox(
                            label = "遭遇",
                            checked = entry.met,
                            enabled = enabled,
                            onCheckedChange = { onMetChange(entry.id, it) },
                        )
                        EncyclopediaCheckbox(
                            label = "所持",
                            checked = entry.owned,
                            enabled = enabled,
                            onCheckedChange = { onOwnedChange(entry.id, it) },
                        )
                        EncyclopediaCheckbox(
                            label = "NEW",
                            checked = entry.isNew,
                            enabled = enabled,
                            onCheckedChange = { onNewChange(entry.id, it) },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun EncyclopediaCheckbox(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SasuraiEncounterDropdown(
    options: List<SasuraiEncounterOption>,
    selectedEncounterId: Long,
    enabled: Boolean,
    onSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.encounterId == selectedEncounterId }
    val selectedLabel = selected?.let { sasuraiEncounterLabel(it) }
        ?: "未登録 ${formatU32(selectedEncounterId)}"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            enabled = enabled,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(sasuraiEncounterLabel(option)) },
                    onClick = {
                        onSelected(option.encounterId)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun sasuraiEncounterLabel(option: SasuraiEncounterOption): String {
    val members = option.yokaiNames.filter { it.isNotBlank() }.joinToString(" / ")
    return "${option.representativeName}  ($members)"
}

@Composable
private fun EmptyDomainText(text: String) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun formatU32(value: Long): String = "0x%08X".format(Locale.ROOT, value and 0xffffffffL)

private fun formatU16(value: Int): String = "0x%04X".format(Locale.ROOT, value and 0xffff)

@Composable
private fun YokaiTabContent(
    entries: List<YokaiEntry>,
    expandedSlot: Int?,
    yokaiOptions: List<YokaiOption>,
    attitudes: List<YokaiAttitude>,
    isCheatMode: Boolean,
    enabled: Boolean,
    onCheatModeChange: (Boolean) -> Unit,
    levelInputMax: Int,
    ivaInputMin: Int,
    ivaInputMax: Int,
    cbInputMin: Int,
    cbInputMax: Int,
    onCardClick: (Int) -> Unit,
    onAddYokai: (Long, Int) -> Unit,
    onDeleteYokai: (Int) -> Unit,
    onYokaiChange: (Int, Long) -> Unit,
    onLevelChange: (Int, Int) -> Unit,
    onAttitudeChange: (Int, Int) -> Unit,
    onAttackLevelChange: (Int, Int) -> Unit,
    onTechniqueLevelChange: (Int, Int) -> Unit,
    onSoultimateLevelChange: (Int, Int) -> Unit,
    onMajimeCorrectionChange: (Int, Int) -> Unit,
    onStateFlagChange: (Int, Int, Boolean) -> Unit,
    onStatChange: (Int, StatGroup, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchText by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<YokaiEntry?>(null) }
    val filtered = entries.filter {
        searchText.isBlank() ||
            it.name.contains(searchText, ignoreCase = true) ||
            it.slot.toString().contains(searchText)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Checkbox(
                checked = isCheatMode,
                onCheckedChange = onCheatModeChange,
            )
            Text("チートモード (LVは最大255、IVA/CBは-128〜127、IVB1/IVB2は0〜15)")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "所持 ${entries.size}/${YokaiParser.MAX_YOKAI}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { showAddDialog = true },
                enabled = enabled && entries.isNotEmpty() && entries.size < YokaiParser.MAX_YOKAI && yokaiOptions.isNotEmpty(),
            ) {
                Text("妖怪を追加")
            }
        }

        OutlinedTextField(
            value = searchText,
            onValueChange = { searchText = it },
            singleLine = true,
            label = { Text("妖怪検索") },
            modifier = Modifier.fillMaxWidth(),
        )

        if (entries.isEmpty()) {
            Text("セーブが未読込です。起動画面からセーブを選択してください。")
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filtered, key = { it.slot }) { entry ->
                val expanded = expandedSlot == entry.slot
                val isLocked = !isCheatMode && (entry.stateFlags and YokaiParser.STATE_FLAG_PT_LOCK) != 0
                val canDelete = enabled && entries.size > 1 && !isLocked
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCardClick(entry.slot) },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(entry.name, fontWeight = FontWeight.Bold)
                                Text("${yokaiClassLabel(entry.yokaiClass)} / Slot ${entry.slot}")
                            }
                            Text("Lv.${entry.level}")
                        }

                        if (expanded) {
                            HorizontalDivider()
                            YokaiStatusEditorPanel(
                                entry = entry,
                                yokaiOptions = yokaiOptions,
                                attitudes = attitudes,
                                isCheatMode = isCheatMode,
                                levelInputMax = levelInputMax,
                                ivaInputMin = ivaInputMin,
                                ivaInputMax = ivaInputMax,
                                cbInputMin = cbInputMin,
                                cbInputMax = cbInputMax,
                                canDelete = canDelete,
                                onRequestDelete = { deleteTarget = entry },
                                onYokaiChange = { onYokaiChange(entry.slot, it) },
                                onLevelChange = { onLevelChange(entry.slot, it) },
                                onAttitudeChange = { onAttitudeChange(entry.slot, it) },
                                onAttackLevelChange = { onAttackLevelChange(entry.slot, it) },
                                onTechniqueLevelChange = { onTechniqueLevelChange(entry.slot, it) },
                                onSoultimateLevelChange = { onSoultimateLevelChange(entry.slot, it) },
                                onMajimeCorrectionChange = { onMajimeCorrectionChange(entry.slot, it) },
                                onStateFlagChange = { mask, flagEnabled -> onStateFlagChange(entry.slot, mask, flagEnabled) },
                                onStatChange = { group, index, value ->
                                    onStatChange(entry.slot, group, index, value)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddYokaiDialog(
            options = yokaiOptions,
            levelInputMax = levelInputMax,
            onDismiss = { showAddDialog = false },
            onConfirm = { yokaiId, level ->
                onAddYokai(yokaiId, level)
                showAddDialog = false
            },
        )
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("妖怪を削除") },
            text = {
                Text("${target.name} (Slot ${target.slot} / Lv.${target.level}) を削除しますか？パーティや装備中の状態も解除されます。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteYokai(target.slot)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("削除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("キャンセル")
                }
            },
        )
    }
}

@Composable
private fun AddYokaiDialog(
    options: List<YokaiOption>,
    levelInputMax: Int,
    onDismiss: () -> Unit,
    onConfirm: (Long, Int) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember(options) { mutableStateOf(options.firstOrNull()?.id) }
    var level by remember { mutableStateOf(1) }
    val normalizedQuery = query.trim().lowercase(Locale.JAPAN)
    val filtered = remember(options, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            options
        } else {
            options.filter {
                it.name.lowercase(Locale.JAPAN).contains(normalizedQuery) ||
                    formatU32(it.id).lowercase(Locale.JAPAN).contains(normalizedQuery)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("妖怪を追加") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("検索") },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(filtered, key = { it.id }) { option ->
                        val isSelected = option.id == selectedId
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedId = option.id },
                        ) {
                            Text(
                                text = option.name,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Lv")
                    CompactNumberField(
                        value = level,
                        min = 1,
                        max = levelInputMax,
                        modifier = Modifier.width(88.dp),
                        onValueChange = { level = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedId?.let { onConfirm(it, level) } },
                enabled = selectedId != null,
            ) {
                Text("追加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        },
    )
}

private val ZERO_STAT = listOf(0, 0, 0, 0, 0)
private val STATUS_LABEL_WIDTH = 44.dp
private val STATUS_CELL_WIDTH = 64.dp
@Composable
private fun YokaiStatusEditorPanel(
    entry: YokaiEntry,
    yokaiOptions: List<YokaiOption>,
    attitudes: List<YokaiAttitude>,
    isCheatMode: Boolean,
    levelInputMax: Int,
    ivaInputMin: Int,
    ivaInputMax: Int,
    cbInputMin: Int,
    cbInputMax: Int,
    canDelete: Boolean,
    onRequestDelete: () -> Unit,
    onYokaiChange: (Long) -> Unit,
    onLevelChange: (Int) -> Unit,
    onAttitudeChange: (Int) -> Unit,
    onAttackLevelChange: (Int) -> Unit,
    onTechniqueLevelChange: (Int) -> Unit,
    onSoultimateLevelChange: (Int) -> Unit,
    onMajimeCorrectionChange: (Int) -> Unit,
    onStateFlagChange: (Int, Boolean) -> Unit,
    onStatChange: (StatGroup, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val finalStatus = YokaiStatusCalculator.calculate(entry)
    val ivaEditableMask = if (isCheatMode) {
        null
    } else {
        YokaiStatRules.ivaEditableMask(entry.yokaiClass)
    }
    val ivaCellMax = if (isCheatMode) {
        ivaInputMax
    } else {
        YokaiStatRules.ivaCellMax(entry.yokaiClass)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        StatusHeadRow(
            name = entry.name,
            yokaiId = entry.id,
            yokaiOptions = yokaiOptions,
            classLabel = yokaiClassLabel(entry.yokaiClass),
            level = entry.level,
            levelInputMax = levelInputMax,
            onYokaiChange = onYokaiChange,
            onLevelChange = onLevelChange,
        )
        AttitudeMajimeRow(
            attitudes = attitudes,
            selectedAttitude = entry.attitudeId,
            correction = entry.majimeCorrection,
            onAttitudeChange = onAttitudeChange,
            onCorrectionChange = onMajimeCorrectionChange,
        )
        StatusHeaderRow()
        StatusReadOnlyRow(label = "BS", values = entry.baseStats?.values() ?: ZERO_STAT)
        StatusEditableRow(
            label = "IVA",
            stat = entry.iva,
            max = ivaCellMax,
            min = ivaInputMin,
            editableMask = ivaEditableMask,
            onValueChange = { i, v -> onStatChange(StatGroup.IVA, i, v) },
        )
        StatusEditableRow(
            label = "IVB1",
            stat = entry.ivb1,
            max = if (isCheatMode) YokaiStatRules.PACKED_IVB_CELL_MAX else YokaiStatRules.IVB1_CELL_MAX,
            maxByIndex = if (isCheatMode) null else YokaiStatRules.IVB1_CELL_MAX_BY_STAT,
            onValueChange = { i, v -> onStatChange(StatGroup.IVB1, i, v) },
        )
        StatusEditableRow(
            label = "IVB2",
            stat = entry.ivb2,
            max = YokaiStatRules.PACKED_IVB_CELL_MAX,
            onValueChange = { i, v -> onStatChange(StatGroup.IVB2, i, v) },
        )
        StatusEditableRow(label = "CB", stat = entry.cb, max = cbInputMax, min = cbInputMin, onValueChange = { i, v -> onStatChange(StatGroup.CB, i, v) })
        StatusReadOnlyRow(label = "最終", values = finalStatus?.values() ?: ZERO_STAT)
        TechniqueRow(
            attackLevel = entry.attackLevel,
            techniqueLevel = entry.techniqueLevel,
            soultimateLevel = entry.soultimateLevel,
            onAttackLevelChange = onAttackLevelChange,
            onTechniqueLevelChange = onTechniqueLevelChange,
            onSoultimateLevelChange = onSoultimateLevelChange,
        )
        StateFlagRow(
            stateFlags = entry.stateFlags,
            onFlagChange = onStateFlagChange,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onRequestDelete,
                enabled = canDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text("この妖怪を削除")
            }
        }
    }
}

@Composable
private fun StatusHeadRow(
    name: String,
    yokaiId: Long,
    yokaiOptions: List<YokaiOption>,
    classLabel: String,
    level: Int,
    levelInputMax: Int,
    onYokaiChange: (Long) -> Unit,
    onLevelChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        YokaiDropdown(
            yokaiOptions = yokaiOptions,
            selectedId = yokaiId,
            selectedName = name,
            onSelected = onYokaiChange,
            modifier = Modifier.weight(1f),
        )
        Text(classLabel)
        CompactNumberField(
            value = level,
            max = levelInputMax,
            modifier = Modifier.width(78.dp),
            onValueChange = onLevelChange,
        )
    }
}

@Composable
private fun AttitudeMajimeRow(
    attitudes: List<YokaiAttitude>,
    selectedAttitude: Int,
    correction: Int,
    onAttitudeChange: (Int) -> Unit,
    onCorrectionChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("性格", modifier = Modifier.width(STATUS_LABEL_WIDTH), fontWeight = FontWeight.Medium)
        AttitudeDropdown(
            attitudes = attitudes,
            selectedId = selectedAttitude,
            onSelected = onAttitudeChange,
            modifier = Modifier.width(132.dp),
        )
        Text("まじめ度")
        CompactNumberField(
            value = correction,
            max = 255,
            modifier = Modifier.width(84.dp),
            onValueChange = onCorrectionChange,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun YokaiDropdown(
    yokaiOptions: List<YokaiOption>,
    selectedId: Long,
    selectedName: String,
    onSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = yokaiOptions.firstOrNull { it.id == selectedId }?.name ?: selectedName

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                .fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            yokaiOptions.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name) },
                    onClick = {
                        onSelected(option.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemKindDropdown(
    options: List<ItemKindOption>,
    selectedId: Long,
    enabled: Boolean,
    onSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.id == selectedId }
    val selectedLabel = selected?.name ?: "ID ${formatU32(selectedId)}"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            enabled = enabled,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name) },
                    onClick = {
                        onSelected(option.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartyMemberDropdown(
    entries: List<YokaiEntry>,
    selectedHandle: Long,
    enabled: Boolean,
    onSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = entries.firstOrNull { it.handle == selectedHandle }
    val selectedLabel = selected?.let { partyMemberLabel(it) }
        ?: if (selectedHandle == 0L) "未設定" else "未登録 ${formatU32(selectedHandle)}"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            enabled = enabled,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(partyMemberLabel(entry)) },
                    onClick = {
                        onSelected(entry.handle)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun partyMemberLabel(entry: YokaiEntry): String {
    return "Slot ${entry.slot}: ${entry.name}  Lv.${entry.level}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GashaPrizeDropdown(
    options: List<GashaPrizeEntry>,
    selectedConfigKey: Long?,
    enabled: Boolean,
    onSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.configKey == selectedConfigKey }
    val selectedLabel = selected?.let { gashaPrizeLabel(it) } ?: "景品を選択"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled && options.isNotEmpty()) expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            enabled = enabled && options.isNotEmpty(),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(gashaPrizeLabel(option)) },
                    onClick = {
                        onSelected(option.configKey)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun gashaPrizeLabel(entry: GashaPrizeEntry): String {
    return "${entry.name}  ${entry.rangeStart}..${entry.rangeEndExclusive - 1}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttitudeDropdown(
    attitudes: List<YokaiAttitude>,
    selectedId: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = attitudes.firstOrNull { it.id == selectedId }?.name ?: "性格ID:$selectedId"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                .fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            attitudes.forEach { attitude ->
                DropdownMenuItem(
                    text = { Text(attitude.name) },
                    onClick = {
                        onSelected(attitude.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusHeaderRow() {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("", modifier = Modifier.width(STATUS_LABEL_WIDTH))
        listOf("HP", "力", "妖", "守", "速").forEach { title ->
            Box(modifier = Modifier.width(STATUS_CELL_WIDTH), contentAlignment = Alignment.Center) {
                Text(title, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun StatusReadOnlyRow(label: String, values: List<Int>) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(STATUS_LABEL_WIDTH), fontWeight = FontWeight.Medium)
        values.forEach { value ->
            Box(modifier = Modifier.width(STATUS_CELL_WIDTH), contentAlignment = Alignment.Center) {
                Text(value.toString())
            }
        }
    }
}

@Composable
private fun StatusEditableRow(
    label: String,
    stat: Stat5,
    max: Int,
    min: Int = 0,
    maxByIndex: List<Int>? = null,
    editableMask: List<Boolean>? = null,
    onValueChange: (Int, Int) -> Unit,
) {
    val values = stat.values()
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(STATUS_LABEL_WIDTH), fontWeight = FontWeight.Medium)
        values.forEachIndexed { index, value ->
            val enabled = editableMask?.getOrElse(index) { true } ?: true
            val cellMax = maxByIndex?.getOrElse(index) { max } ?: max
            if (enabled) {
                CompactNumberField(
                    value = value,
                    max = cellMax,
                    min = min,
                    modifier = Modifier
                        .width(STATUS_CELL_WIDTH)
                        .padding(horizontal = 1.dp),
                    onValueChange = { onValueChange(index, it) },
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(STATUS_CELL_WIDTH)
                        .padding(horizontal = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(value.toString())
                }
            }
        }
    }
}

@Composable
private fun TechniqueRow(
    attackLevel: Int,
    techniqueLevel: Int,
    soultimateLevel: Int,
    onAttackLevelChange: (Int) -> Unit,
    onTechniqueLevelChange: (Int) -> Unit,
    onSoultimateLevelChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("技Lv", modifier = Modifier.width(STATUS_LABEL_WIDTH), fontWeight = FontWeight.Medium)
        Text("攻")
        CompactNumberField(
            value = attackLevel,
            max = 99,
            modifier = Modifier.width(72.dp),
            onValueChange = onAttackLevelChange,
        )
        Text("妖")
        CompactNumberField(
            value = techniqueLevel,
            max = 99,
            modifier = Modifier.width(72.dp),
            onValueChange = onTechniqueLevelChange,
        )
        Text("必")
        CompactNumberField(
            value = soultimateLevel,
            max = 99,
            modifier = Modifier.width(72.dp),
            onValueChange = onSoultimateLevelChange,
        )
    }
}


@Composable
private fun StateFlagRow(
    stateFlags: Int,
    onFlagChange: (Int, Boolean) -> Unit,
) {
    val lockMask = 0x03
    val bookMask = 0x04
    val newMask = 0x08

    val lockEnabled = stateFlags and lockMask == lockMask
    val bookEnabled = stateFlags and bookMask != 0
    val newEnabled = stateFlags and newMask != 0

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = lockEnabled, onCheckedChange = { onFlagChange(lockMask, it) })
                Text("おわかれ不可")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = bookEnabled, onCheckedChange = { onFlagChange(bookMask, it) })
                Text("本使用済み")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = newEnabled, onCheckedChange = { onFlagChange(newMask, it) })
                Text("NEW!")
            }
        }
    }
}


@Composable
private fun CompactNumberField(
    value: Int,
    max: Int,
    min: Int = 0,
    modifier: Modifier = Modifier,
    onValueChange: (Int) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }

    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            if (input.isBlank()) return@OutlinedTextField

            val parsed = input.toIntOrNull() ?: return@OutlinedTextField
            val clamped = parsed.coerceIn(min, max)
            onValueChange(clamped)
            if (clamped.toString() != input) {
                text = clamped.toString()
            }
        },
        modifier = modifier.onFocusChanged { state ->
            if (!state.isFocused) {
                val parsed = text.toIntOrNull()
                val fixed = parsed?.coerceIn(min, max) ?: 0.coerceIn(min, max)
                onValueChange(fixed)
                text = fixed.toString()
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (min < 0) KeyboardType.Text else KeyboardType.Number,
        ),
        singleLine = true,
    )
}

@Preview(showBackground = true)
@Composable
private fun AppPreview() {
    YwEditorTheme {
        Column(Modifier.padding(16.dp)) {
            Text("プレビュー")
            Spacer(Modifier.height(8.dp))
            Text("実機で Shizuku 接続後に動作します")
        }
    }
}
