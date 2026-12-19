package com.zzupocket.app.ui.campus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.DEFAULT_ELECTRICITY_GROUPS
import com.zzupocket.app.data.whpu.WHPU_GENERAL_ELECTRICITY
import com.zzupocket.app.data.whpu.WhpuCardException
import com.zzupocket.app.data.whpu.WhpuCardOwner
import com.zzupocket.app.data.whpu.WhpuCardSession
import com.zzupocket.app.data.whpu.WhpuElectricityDirectorySnapshot
import com.zzupocket.app.data.whpu.WhpuElectricityException
import com.zzupocket.app.data.whpu.WhpuElectricityFeeItem
import com.zzupocket.app.data.whpu.WhpuElectricityOption
import com.zzupocket.app.data.whpu.WhpuElectricityProvider
import com.zzupocket.app.data.whpu.WhpuElectricityRepository
import com.zzupocket.app.data.whpu.WhpuElectricityRoom
import com.zzupocket.app.data.whpu.WhpuElectricityStep
import com.zzupocket.app.data.whpu.cardDateTime
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.EmptyStateCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.SharedKeys
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.components.defaultCardBorder
import com.zzupocket.app.ui.components.defaultCardColor
import com.zzupocket.app.ui.components.sharedBoundsIfAvailable
import com.zzupocket.app.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WhpuElectricityViewModel(
    private val repository: WhpuElectricityRepository = AppGraph.whpuElectricityRepository,
    private val provider: WhpuElectricityProvider = AppGraph.whpuElectricityProvider,
    private val session: WhpuCardSession = AppGraph.whpuCardSession,
    private val onCacheChanged: suspend () -> Unit = {
        AppGraph.appContextOrNull()?.let { com.zzupocket.app.ui.widget.Widgets.refreshAll(it) }
    },
) : ViewModel() {
    val cache = repository.observeCurrent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var needsLogin by mutableStateOf(false)
        private set
    var pickerOpen by mutableStateOf(false)
        private set
    var picker by mutableStateOf<WhpuElectricityDirectorySnapshot?>(null)
        private set
    var availableGroups by mutableStateOf<List<WhpuElectricityFeeItem>>(DEFAULT_ELECTRICITY_GROUPS)
        private set
    var groupsLoading by mutableStateOf(false)
        private set
    var groupsMessage by mutableStateOf<String?>(null)
        private set
    private var selectedGroupName: String? = null
    private var generation = 0L
    private var job: Job? = null
    private var groupJob: Job? = null

    fun loadGroups() {
        groupJob?.cancel()
        groupsLoading = true
        groupsMessage = null
        groupJob = viewModelScope.launch {
            try {
                val discovered = provider.feeItems()
                if (discovered.isNotEmpty()) {
                    availableGroups = discovered
                } else {
                    availableGroups = DEFAULT_ELECTRICITY_GROUPS
                    groupsMessage = "未从学校目录读到电费分组，已显示默认分组。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuElectricityException.SessionExpired) {
                availableGroups = DEFAULT_ELECTRICITY_GROUPS
                groupsMessage = "请先点击「学校登录 / 官方网页」登录并进入虚拟卡，再读取最新分组。"
            } catch (_: Exception) {
                val observed = session.observedFeeItems()
                availableGroups = if (observed.isNotEmpty()) observed + DEFAULT_ELECTRICITY_GROUPS else DEFAULT_ELECTRICITY_GROUPS
                groupsMessage = if (observed.isNotEmpty()) {
                    "已加载网页中访问过的电费分组。"
                } else {
                    "暂未读到动态分组，可先在官方网页打开对应电费充值页后再试。"
                }
            } finally {
                groupsLoading = false
            }
        }
    }

    fun startSelection(feeItemId: String = WHPU_GENERAL_ELECTRICITY, discoveredName: String? = null) {
        selectedGroupName = discoveredName
        pickerOpen = true
        picker = null
        loadDirectory(feeItemId, emptyList(), null)
    }

    fun previousLevel() {
        val current = picker ?: return
        if (!busy && current.steps.isNotEmpty()) loadDirectory(current.feeItemId, current.steps.dropLast(1), current.owner)
    }

    fun choose(option: WhpuElectricityOption) {
        val current = picker ?: return
        if (busy || option !in current.directory.options) return
        val field = current.directory.levels[current.steps.size]
        val steps = current.steps + WhpuElectricityStep(field, option)
        if (steps.size < current.directory.levels.size) loadDirectory(current.feeItemId, steps, current.owner)
        else refresh(WhpuElectricityRoom(current.owner, current.feeItemId, steps, discoveredName = selectedGroupName))
    }

    private fun loadDirectory(feeItemId: String, steps: List<WhpuElectricityStep>, owner: WhpuCardOwner?) = request { revision ->
        val result = provider.directory(feeItemId = feeItemId, steps = steps, expectedOwner = owner)
        session.withCurrent(result.sessionRevision) {
            if (revision != generation) throw CancellationException()
            repository.acceptOwner(result.owner)
        }
        if (revision == generation) {
            picker = result
            refreshWidgets()
        }
    }

    fun refresh(room: WhpuElectricityRoom) = request { revision ->
        repository.refresh(room) { revision == generation }
        if (revision == generation) {
            pickerOpen = false
            picker = null
            message = "已保存电费查询结果"
            refreshWidgets()
        }
    }

    fun refreshSingle(room: WhpuElectricityRoom) = request { revision ->
        repository.refreshAll(listOf(room)) { revision == generation }
        if (revision == generation) {
            message = "已刷新 ${room.label}"
            refreshWidgets()
        }
    }

    fun refreshAll(rooms: List<WhpuElectricityRoom>) = request { revision ->
        if (rooms.isEmpty()) return@request
        val result = repository.refreshAll(rooms) { revision == generation }
        if (revision == generation) {
            message = if (result.failedRooms.isEmpty()) {
                if (result.totalCount > 1) "已刷新全部 ${result.refreshedCount} 个房间" else "已保存电费查询结果"
            } else {
                val failedLabel = result.failedRooms.joinToString("、") { it.label }
                "已刷新 ${result.refreshedCount}/${result.totalCount} 个房间；${failedLabel} 查询失败，原缓存保留。"
            }
            refreshWidgets()
        }
    }

    fun select(room: WhpuElectricityRoom) = request {
        repository.select(room)
        refreshWidgets()
    }

    fun clear(owner: WhpuCardOwner) = request {
        repository.clear(owner)
        message = "已清除该账号的本地电费缓存"
        refreshWidgets()
    }

    fun closePicker() {
        generation++
        job?.cancel()
        job = null
        busy = false
        pickerOpen = false
        picker = null
    }

    private fun request(block: suspend (Long) -> Unit) {
        job?.cancel()
        val revision = ++generation
        busy = true
        message = null
        needsLogin = false
        job = viewModelScope.launch {
            try {
                block(revision)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuElectricityException) {
                if (revision == generation) {
                    message = e.message
                    needsLogin = e is WhpuElectricityException.SessionExpired || e is WhpuElectricityException.SessionChanged
                }
            } catch (_: WhpuCardException.SessionChanged) {
                if (revision == generation) {
                    message = "登录状态已变化，请重新登录"
                    needsLogin = true
                }
            } catch (_: Exception) {
                if (revision == generation) message = "电费查询未完成，已有缓存保留。"
            } finally {
                if (revision == generation) busy = false
            }
        }
    }

    private suspend fun refreshWidgets() {
        try {
            onCacheChanged()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "电费缓存已更新，桌面组件稍后更新。"
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WhpuElectricityScreen(
    onBack: () -> Unit,
    onLogin: () -> Unit,
    model: WhpuElectricityViewModel = viewModel(),
) {
    val cache by model.cache.collectAsStateWithLifecycle()
    var groups by rememberSaveable { mutableStateOf(false) }
    var clearOwner by remember { mutableStateOf<WhpuCardOwner?>(null) }
    val openSchool = { model.closePicker(); onLogin() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "宿舍电费",
                onBack = onBack,
                centered = true,
                actions = {
                    if (model.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 14.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            item(key = "controls") {
                val savedRooms = cache?.readings.orEmpty().map { it.room }
                val refreshLabel = when {
                    model.busy -> "正在查询…"
                    savedRooms.size > 1 -> "刷新全部房间 (${savedRooms.size})"
                    else -> "刷新所选房间"
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (savedRooms.size > 1) model.refreshAll(savedRooms)
                                else cache?.selectedRoom?.let(model::refresh)
                            },
                            enabled = !model.busy && savedRooms.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(refreshLabel)
                        }
                        FilledTonalButton(
                            onClick = { groups = true; model.loadGroups() },
                            enabled = !model.busy,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选择房间")
                        }
                        OutlinedButton(
                            onClick = openSchool,
                            enabled = !model.busy,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("学校登录 / 官方网页")
                        }
                    }

                    model.message?.let { msg ->
                        InlineMessageBanner(
                            text = msg,
                            isError = model.needsLogin || msg.contains("失败") || msg.contains("不可用") || msg.contains("未完成") || msg.contains("失效"),
                        )
                    }

                    Text(
                        text = "显示人民币余额；照明与空调分别选择。缴费请进入官方网页。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val current = cache
            if (current == null || current.readings.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.sharedBoundsIfAvailable(SharedKeys.ELECTRICITY)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Bolt,
                            title = "尚未保存电费查询结果",
                            description = "先在学校网页登录并返回，再选择自己的房间查询。",
                        )
                    }
                }
            } else {
                item(key = "rooms_header") {
                    SectionHeader("已保存房间 · 点击切换首页与小组件显示")
                }
                items(
                    items = current.readings,
                    key = { "${it.room.feeItemId}:${it.room.steps.joinToString("/") { s -> s.option.value }}" },
                ) { reading ->
                    val selected = current.selectedRoom == reading.room
                    val isLow = reading.value.number.toDoubleOrNull()?.let { it < 15.0 } == true
                    Surface(
                        onClick = { model.select(reading.room) },
                        enabled = !model.busy,
                        shape = RoundedCornerShape(20.dp),
                        color = defaultCardColor(),
                        border = defaultCardBorder(highlighted = selected),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (selected) Modifier.sharedBoundsIfAvailable(SharedKeys.ELECTRICITY)
                                else Modifier
                            ),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TintedIconBadge(
                                    icon = Icons.Rounded.Bolt,
                                    tint = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = reading.room.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = reading.value.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (selected) {
                                    StatusPill(text = "当前选择")
                                }
                                IconButton(
                                    onClick = { model.refreshSingle(reading.room) },
                                    enabled = !model.busy,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "单独刷新 ${reading.room.label}",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                text = reading.value.formatted,
                                style = MaterialTheme.typography.displaySmall.tabular(),
                                fontWeight = FontWeight.Bold,
                                color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                            if (reading.value.unitNote.isNotEmpty()) {
                                Text(
                                    text = reading.value.unitNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "本地缓存 · 更新于 ${cardDateTime(reading.fetchedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item(key = "clear_btn") {
                    TextButton(
                        onClick = { clearOwner = current.owner },
                        enabled = !model.busy,
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("清除本地电费缓存")
                    }
                }
            }
        }
    }

    if (groups) {
        AlertDialog(
            onDismissRequest = { groups = false },
            title = { Text("查询分组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (model.groupsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    model.groupsMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    ElectricityGroupOptions(
                        items = model.availableGroups,
                        onSelectItem = { item ->
                            groups = false
                            model.startSelection(item.feeItemId, if (item.dynamic) item.name else null)
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = model::loadGroups, enabled = !model.groupsLoading) { Text("刷新分组") }
            },
            confirmButton = { TextButton(onClick = { groups = false }) { Text("关闭") } },
        )
    }

    if (model.pickerOpen) {
        val current = model.picker
        val field = current?.directory?.levels?.getOrNull(current.steps.size)
        AlertDialog(
            onDismissRequest = model::closePicker,
            title = { Text(field?.let { "选择${it.name}" } ?: "选择房间") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (current != null && current.steps.isNotEmpty()) {
                        Text(
                            text = current.steps.joinToString(" · ") { it.option.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    model.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (model.needsLogin) TextButton(onClick = openSchool) { Text("前往学校登录") }
                    if (current != null && current.directory.options.isEmpty()) {
                        Text("学校暂未返回可选项，可返回上一层或使用官方网页。")
                    }
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(current?.directory?.options.orEmpty()) { option ->
                            TextButton(
                                onClick = { model.choose(option) },
                                enabled = !model.busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(option.name, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = model::closePicker) { Text("关闭") } },
            dismissButton = {
                if (current?.steps?.isNotEmpty() == true) {
                    TextButton(onClick = model::previousLevel, enabled = !model.busy) { Text("上一层") }
                }
            },
        )
    }

    clearOwner?.let { owner ->
        AlertDialog(
            onDismissRequest = { clearOwner = null },
            title = { Text("清除本地电费缓存？") },
            text = { Text("删除该账号在本机保存的电费查询结果与房间选择，不影响校园卡、课表或学校账户中的绑定。") },
            confirmButton = { TextButton(onClick = { clearOwner = null; model.clear(owner) }) { Text("清除") } },
            dismissButton = { TextButton(onClick = { clearOwner = null }) { Text("取消") } },
        )
    }
}

@Composable
internal fun ElectricityGroupOptions(
    onSelect: (String) -> Unit,
) = ElectricityGroupOptions(
    items = DEFAULT_ELECTRICITY_GROUPS,
    onSelectItem = { onSelect(it.feeItemId) },
)

@Composable
internal fun ElectricityGroupOptions(
    items: List<WhpuElectricityFeeItem>,
    onSelectItem: (WhpuElectricityFeeItem) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            Button(
                onClick = { onSelectItem(item) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(item.name)
            }
        }
    }
}
