package com.zzupocket.app.ui.campus

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.prefs.AppVisualStyle
import com.zzupocket.app.data.whpu.WhpuTuitionBillItem
import com.zzupocket.app.data.whpu.WhpuTuitionCategory
import com.zzupocket.app.data.whpu.WhpuTuitionException
import com.zzupocket.app.data.whpu.WhpuTuitionOrder
import com.zzupocket.app.data.whpu.WhpuTuitionReceipt
import com.zzupocket.app.data.whpu.WhpuTuitionRecordDetail
import com.zzupocket.app.data.whpu.WhpuTuitionUnpaidItem
import com.zzupocket.app.data.whpu.cardDateTime
import com.zzupocket.app.data.whpu.formatTuitionMoney
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.EmptyStateCard
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.StatusPill
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.components.bouncyClickable
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.LocalVisualStyle
import com.zzupocket.app.ui.theme.TactileColors
import com.zzupocket.app.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TuitionTab(val label: String) {
    UNPAID("待缴明细"),
    ORDERS("缴费历史"),
    RECEIPTS("电子收费单"),
}

class WhpuTuitionViewModel : ViewModel() {
    private val repo = AppGraph.whpuTuitionRepository
    private val provider = AppGraph.whpuTuitionProvider

    val cache = repo.observeCurrent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    var detailSheetOpen by mutableStateOf(false)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var detailError by mutableStateOf<String?>(null)
        private set
    var activeDetail by mutableStateOf<WhpuTuitionRecordDetail?>(null)
        private set

    var invoiceDialogOpen by mutableStateOf(false)
        private set
    var invoiceLoading by mutableStateOf(false)
        private set
    var invoiceError by mutableStateOf<String?>(null)
        private set
    var billItems by mutableStateOf<List<WhpuTuitionBillItem>>(emptyList())
        private set
    var selectedBillIndex by mutableIntStateOf(0)
        private set
    internal var renderedInvoice by mutableStateOf<RenderedInvoicePages?>(null)
        private set

    fun refresh() {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                val result = repo.refresh()
                message = if (result.summary.hasUnpaid) {
                    "已同步：待缴 ${formatTuitionMoney(result.summary.totalUnpaid)}，共 ${result.orders.size} 笔历史记录"
                } else {
                    "已同步：当前无待缴学费，共 ${result.orders.size} 笔历史记录"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuTuitionException) {
                message = e.message
            } catch (_: Exception) {
                message = "查询失败，本地缓存保留。"
            } finally {
                busy = false
            }
        }
    }

    fun openOrderDetail(order: WhpuTuitionOrder) {
        detailSheetOpen = true
        detailLoading = true
        detailError = null
        activeDetail = null
        viewModelScope.launch {
            try {
                activeDetail = provider.fetchOrderDetail(order.queryId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuTuitionException) {
                detailError = e.message
            } catch (_: Exception) {
                detailError = "订单明细加载失败，请稍后重试。"
            } finally {
                detailLoading = false
            }
        }
    }

    fun openReceiptDetail(receipt: WhpuTuitionReceipt) {
        detailSheetOpen = true
        detailLoading = true
        detailError = null
        activeDetail = null
        viewModelScope.launch {
            try {
                activeDetail = provider.fetchReceiptDetail(receipt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuTuitionException) {
                detailError = e.message
            } catch (_: Exception) {
                detailError = "收费单明细加载失败，请稍后重试。"
            } finally {
                detailLoading = false
            }
        }
    }

    fun closeDetailSheet() {
        detailSheetOpen = false
    }

    fun openInvoicePreview(context: android.content.Context, detail: WhpuTuitionRecordDetail) {
        if (!detail.canQueryBill) return
        invoiceDialogOpen = true
        invoiceLoading = true
        invoiceError = null
        billItems = emptyList()
        selectedBillIndex = 0
        renderedInvoice = null
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                val items = provider.fetchBillItems(detail.billPid, detail.billQueryType, detail.billFeeType)
                if (items.isEmpty()) {
                    invoiceError = "电子票据尚未生成完成，请稍后再试。"
                } else {
                    billItems = items
                    loadInvoiceAsset(appContext, 0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuTuitionException) {
                invoiceError = e.message
            } catch (_: Exception) {
                invoiceError = "电子发票查询失败，请重新登录后重试。"
            } finally {
                invoiceLoading = false
            }
        }
    }

    fun selectBill(context: android.content.Context, index: Int) {
        if (index !in billItems.indices || index == selectedBillIndex) return
        selectedBillIndex = index
        invoiceLoading = true
        invoiceError = null
        renderedInvoice = null
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                loadInvoiceAsset(appContext, index)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuTuitionException) {
                invoiceError = e.message
            } catch (_: Exception) {
                invoiceError = "票据加载失败，请稍后重试。"
            } finally {
                invoiceLoading = false
            }
        }
    }

    private suspend fun loadInvoiceAsset(appContext: android.content.Context, index: Int) {
        val target = billItems.getOrNull(index) ?: return
        val downloaded = provider.downloadBillAsset(target)
        renderedInvoice = WhpuTuitionInvoiceSupport.renderForPreview(appContext, downloaded)
    }

    fun closeInvoiceDialog() {
        invoiceDialogOpen = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhpuTuitionScreen(
    onBack: () -> Unit,
    onOpenOfficialWeb: (initialUrl: String?) -> Unit,
    model: WhpuTuitionViewModel = viewModel(),
) {
    val context = LocalContext.current
    val cache by model.cache.collectAsStateWithLifecycle()
    val current = cache
    var activeTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val activeTab = TuitionTab.entries.getOrElse(activeTabIndex) { TuitionTab.UNPAID }
    var expandedItemKeys by remember { mutableStateOf(setOf<String>()) }

    // 进入学费页即自动确认本次待缴提示，避免在「校园」Tab 重复弹窗/提示。
    LaunchedEffect(current?.unpaidFingerprint) {
        val fp = current?.unpaidFingerprint ?: return@LaunchedEffect
        AppGraph.uiPrefsStore.dismissTuitionUnpaidReminder(fp)
    }

    val unpaidGroups = remember(current?.unpaidItems) {
        current?.unpaidItems.orEmpty().groupBy { it.periodCode.ifBlank { "当前待缴" } }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "学费缴纳",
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
                    } else {
                        IconButton(onClick = model::refresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (current != null) {
                item(key = "tuition_hero") {
                    TuitionSummaryHeroCard(
                        summary = current.summary,
                        fetchedAt = current.fetchedAt,
                    )
                }
            }

            item(key = "tuition_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = model::refresh,
                            enabled = !model.busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (model.busy) "正在同步…" else "刷新学费")
                        }
                        OutlinedButton(
                            onClick = { onOpenOfficialWeb(null) },
                            enabled = !model.busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("登录 / 微信缴费")
                        }
                    }

                    current?.summary?.takeIf { it.paymentPaused && !it.pauseNotice.isNullOrBlank() }?.let { s ->
                        InlineMessageBanner(text = s.pauseNotice.orEmpty(), isError = false)
                    }

                    model.message?.let { msg ->
                        InlineMessageBanner(
                            text = msg,
                            isError = msg.contains("失败") || msg.contains("失效") || msg.contains("拒绝") || msg.contains("异常"),
                        )
                    }
                }
            }

            if (current == null) {
                item(key = "tuition_empty") {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                        title = "尚未同步学费信息",
                        description = "在官方融合门户中登录并进入“学生网上缴费系统”，即可同步待缴学费、历史记录与电子发票，也可直接发起微信缴费。",
                        action = {
                            Button(
                                onClick = { onOpenOfficialWeb(null) },
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text("前往官方缴费系统")
                            }
                        },
                    )
                }
            } else {
                item(key = "tuition_tabs") {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        TuitionTab.entries.forEachIndexed { idx, tab ->
                            SegmentedButton(
                                selected = activeTab == tab,
                                onClick = { activeTabIndex = idx },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = TuitionTab.entries.size,
                                ),
                                label = {
                                    val count = when (tab) {
                                        TuitionTab.UNPAID -> current.unpaidItems.size
                                        TuitionTab.ORDERS -> current.orders.size
                                        TuitionTab.RECEIPTS -> current.receipts.size
                                    }
                                    Text(
                                        text = if (count > 0) "${tab.label} $count" else tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }

                when (activeTab) {
                    TuitionTab.UNPAID -> {
                        if (current.unpaidItems.isEmpty()) {
                            item(key = "unpaid_clear") {
                                EmptyStateCard(
                                    icon = Icons.Rounded.CheckCircle,
                                    title = "当前无待缴学费",
                                    description = "所有应缴项目均已结清，可切换至“缴费历史”或“电子收费单”查看记录与打印发票。",
                                )
                            }
                        } else {
                            unpaidGroups.forEach { (period, items) ->
                                item(key = "unpaid_group_$period") {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SectionHeader(
                                            title = if (period.all { it.isDigit() }) "${period}学年待缴" else period,
                                            trailing = {
                                                Text(
                                                    text = "${items.size} 项",
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            },
                                        )
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                items.forEachIndexed { index, item ->
                                                    val expanded = item.stableKey in expandedItemKeys
                                                    UnpaidItemRow(
                                                        item = item,
                                                        expanded = expanded,
                                                        showDivider = index < items.lastIndex,
                                                        onToggle = {
                                                            expandedItemKeys = if (expanded) {
                                                                expandedItemKeys - item.stableKey
                                                            } else {
                                                                expandedItemKeys + item.stableKey
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TuitionTab.ORDERS -> {
                        if (current.orders.isEmpty()) {
                            item(key = "orders_empty") {
                                EmptyStateCard(
                                    icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                                    title = "暂无缴费订单",
                                    description = "当前账号下未查询到网上支付历史订单，可切换“电子收费单”核对财务收据。",
                                )
                            }
                        } else {
                            items(
                                items = current.orders,
                                key = { "order_${it.queryId}_${it.orderNo}" },
                            ) { order ->
                                TuitionOrderCard(
                                    order = order,
                                    onClick = { model.openOrderDetail(order) },
                                )
                            }
                        }
                    }

                    TuitionTab.RECEIPTS -> {
                        if (current.receipts.isEmpty()) {
                            item(key = "receipts_empty") {
                                EmptyStateCard(
                                    icon = Icons.Rounded.Description,
                                    title = "暂无电子收费单",
                                    description = "当前未查询到财务收费单记录。",
                                )
                            }
                        } else {
                            items(
                                items = current.receipts,
                                key = { "receipt_${it.stableKey}" },
                            ) { receipt ->
                                TuitionReceiptCard(
                                    receipt = receipt,
                                    onClick = { model.openReceiptDetail(receipt) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (model.detailSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = model::closeDetailSheet,
            sheetState = sheetState,
        ) {
            TuitionDetailSheetContent(
                loading = model.detailLoading,
                error = model.detailError,
                detail = model.activeDetail,
                onQueryInvoice = { detail ->
                    model.openInvoicePreview(context, detail)
                },
                onOpenApplyPage = { applyUrl ->
                    model.closeDetailSheet()
                    onOpenOfficialWeb(applyUrl)
                },
                onClose = model::closeDetailSheet,
            )
        }
    }

    if (model.invoiceDialogOpen) {
        TuitionInvoicePreviewDialog(
            loading = model.invoiceLoading,
            error = model.invoiceError,
            bills = model.billItems,
            selectedIndex = model.selectedBillIndex,
            rendered = model.renderedInvoice,
            onSelectBill = { idx -> model.selectBill(context, idx) },
            onDismiss = model::closeInvoiceDialog,
        )
    }
}

@Composable
private fun TuitionSummaryHeroCard(
    summary: com.zzupocket.app.data.whpu.WhpuTuitionSummary,
    fetchedAt: Long,
) {
    val dark = LocalIsDarkTheme.current
    val style = LocalVisualStyle.current
    val primary = MaterialTheme.colorScheme.primary
    val hasUnpaid = summary.hasUnpaid

    val gradient = remember(primary, dark, hasUnpaid) {
        val accent = if (hasUnpaid) Color(0xFFD97706) else primary
        if (dark) {
            Brush.linearGradient(
                listOf(
                    lerp(Color(0xFF141824), accent, 0.16f),
                    lerp(Color(0xFF1D2234), accent, 0.34f),
                    lerp(Color(0xFF111520), accent, 0.22f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    lerp(Color(0xFF1A242D), accent, 0.44f),
                    lerp(Color(0xFF233845), accent, 0.62f),
                ),
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.22f),
                    Color.White.copy(alpha = 0.06f),
                ),
            ),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "武汉轻工大学 · 统一支付平台",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (hasUnpaid) {
                            Color(0xFFF59E0B).copy(alpha = 0.28f)
                        } else {
                            Color(0xFF22C55E).copy(alpha = 0.24f)
                        },
                    ) {
                        Text(
                            text = if (hasUnpaid) "待缴 ${summary.totalUnpaidCount} 项" else "已缴清",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (hasUnpaid) "当前待缴总额" else "当前应缴余额",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Text(
                        text = formatTuitionMoney(summary.totalUnpaid),
                        style = MaterialTheme.typography.displaySmall.tabular(),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    val breakdown = buildList {
                        if (summary.tuitionUnpaidCount > 0) add("学费 ${formatTuitionMoney(summary.tuitionUnpaid)}")
                        if (summary.otherUnpaidCount > 0) add("其他 ${formatTuitionMoney(summary.otherUnpaid)}")
                        summary.paidTotal?.takeIf { it != "0.00" }?.let { add("累计实交 ${formatTuitionMoney(it)}") }
                    }
                    if (breakdown.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = if (style == AppVisualStyle.TACTILE) 0.14f else 0.12f),
                        ) {
                            Text(
                                text = breakdown.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                Text(
                    text = "本地缓存 · 更新于 ${cardDateTime(fetchedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.64f),
                )
            }
        }
    }
}

@Composable
private fun UnpaidItemRow(
    item: WhpuTuitionUnpaidItem,
    expanded: Boolean,
    showDivider: Boolean,
    onToggle: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bouncyClickable(pressedScale = 0.99f, onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TintedIconBadge(
                icon = Icons.Rounded.AccountBalance,
                tint = if (item.category == WhpuTuitionCategory.TUITION) {
                    MaterialTheme.colorScheme.primary
                } else {
                    TactileColors.AccentOrange
                },
                size = 36.dp,
                iconSize = 18.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.itemName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    StatusPill(
                        text = if (item.category == WhpuTuitionCategory.TUITION) "学费" else "其他",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = "应收 ${formatTuitionMoney(item.receivableAmount)}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatTuitionMoney(item.unpaidAmount),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起明细" else "展开明细",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DetailMetricRow("应收金额", formatTuitionMoney(item.receivableAmount))
                item.paidAmount?.let { DetailMetricRow("实交金额", formatTuitionMoney(it)) }
                item.reductionAmount?.takeIf { it != "0.00" }?.let { DetailMetricRow("减免金额", formatTuitionMoney(it)) }
                item.deferredAmount?.takeIf { it != "0.00" }?.let { DetailMetricRow("缓缴金额", formatTuitionMoney(it)) }
                item.refundAmount?.takeIf { it != "0.00" }?.let { DetailMetricRow("退费金额", formatTuitionMoney(it)) }
                item.payableAmount?.let { DetailMetricRow("应缴金额", formatTuitionMoney(it)) }
                DetailMetricRow("当前欠费", formatTuitionMoney(item.unpaidAmount), emphasize = true)
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 64.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun TuitionOrderCard(
    order: WhpuTuitionOrder,
    onClick: () -> Unit,
) {
    val dark = LocalIsDarkTheme.current
    val successColor = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val statusColor = if (order.isSuccess) successColor else MaterialTheme.colorScheme.error

    GlassCard(
        onClick = if (order.isSuccess) onClick else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = order.feeType.ifBlank { "校园缴费" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = order.dateTimeText.ifBlank { "时间未知" },
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = formatTuitionMoney(order.amount),
                    style = MaterialTheme.typography.titleLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(
                    text = order.status.ifBlank { "已完成" },
                    containerColor = statusColor.copy(alpha = 0.14f),
                    contentColor = statusColor,
                )
                val meta = listOf(order.bank, order.channel).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (order.isSuccess) {
                    Text(
                        text = "明细与发票 ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = "订单号 ${order.orderNo}",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TuitionReceiptCard(
    receipt: WhpuTuitionReceipt,
    onClick: () -> Unit,
) {
    GlassCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TintedIconBadge(
                icon = Icons.Rounded.Description,
                tint = if (receipt.kind == WhpuTuitionCategory.TUITION) {
                    MaterialTheme.colorScheme.primary
                } else {
                    TactileColors.AccentOrange
                },
                size = 40.dp,
                iconSize = 20.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = receipt.subtitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val dateLabel = listOf(receipt.date, receipt.week).filter { it.isNotBlank() }.joinToString(" · ")
                Text(
                    text = dateLabel.ifBlank { receipt.receiptNo },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = formatTuitionMoney(receipt.amount),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "明细与电子票 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun TuitionDetailSheetContent(
    loading: Boolean,
    error: String?,
    detail: WhpuTuitionRecordDetail?,
    onQueryInvoice: (WhpuTuitionRecordDetail) -> Unit,
    onOpenApplyPage: (String) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = detail?.title ?: "缴费明细",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            error != null -> {
                InlineMessageBanner(text = error, isError = true)
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("关闭") }
            }
            detail != null -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = formatTuitionMoney(detail.amount),
                            style = MaterialTheme.typography.headlineMedium.tabular(),
                            fontWeight = FontWeight.Bold,
                        )
                        DetailMetricRow("状态", detail.status.ifBlank { "已完成" })
                        if (detail.recordNo.isNotBlank()) DetailMetricRow("单号", detail.recordNo)
                        if (detail.timeText.isNotBlank()) DetailMetricRow("时间", detail.timeText)
                        if (detail.bank.isNotBlank()) DetailMetricRow("支付渠道", detail.bank)
                        if (detail.organization.isNotBlank()) DetailMetricRow("收款方", detail.organization)
                        detail.billNo?.let { DetailMetricRow("票据号", it) }
                        if (detail.billAble) {
                            val billStatusText = when {
                                detail.billCreated -> "已生成电子票据"
                                detail.needsApply -> "待申请开具"
                                else -> "处理中"
                            }
                            DetailMetricRow("电子票据", billStatusText, emphasize = detail.billCreated)
                        }
                    }
                }

                detail.groups.forEach { group ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = group.periodLabel.ifBlank { "收费项目" },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            group.items.forEachIndexed { idx, line ->
                                DetailMetricRow(line.name, formatTuitionMoney(line.amount))
                                line.extras.forEach { (k, v) ->
                                    if (k.isNotBlank() || v.isNotBlank()) {
                                        Text(
                                            text = "$k：$v",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (idx < group.items.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                    )
                                }
                            }
                        }
                    }
                }

                if (detail.canQueryBill) {
                    Button(
                        onClick = { onQueryInvoice(detail) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("查看 / 打印电子发票")
                    }
                } else if (detail.billAble && detail.needsApply && !detail.billApplyUrl.isNullOrBlank()) {
                    FilledTonalButton(
                        onClick = { onOpenApplyPage(detail.billApplyUrl) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("前往官方页申请开票")
                    }
                }
            }
        }
    }
}

@Composable
private fun TuitionInvoicePreviewDialog(
    loading: Boolean,
    error: String?,
    bills: List<WhpuTuitionBillItem>,
    selectedIndex: Int,
    rendered: RenderedInvoicePages?,
    onSelectBill: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var scale by remember(rendered) { mutableFloatStateOf(1f) }
    var offset by remember(rendered) { mutableStateOf(Offset.Zero) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(rendered?.mimeType ?: "application/pdf"),
    ) { uri ->
        val currentRendered = rendered ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            actionMessage = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        currentRendered.cachedFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("无法写入目标文件")
                }
                "已保存电子发票"
            }.getOrElse { "保存失败，请重试。" }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = rendered?.suggestedFileName ?: "电子发票预览",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (bills.size > 1) {
                            Text(
                                text = "第 ${selectedIndex + 1} / ${bills.size} 张",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (rendered != null) {
                        IconButton(
                            onClick = {
                                actionMessage = WhpuTuitionInvoiceSupport.shareInvoice(context, rendered)
                            },
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "分享")
                        }
                    }
                }

                if (bills.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        bills.forEachIndexed { idx, bill ->
                            FilledTonalButton(
                                onClick = { onSelectBill(idx) },
                                enabled = idx != selectedIndex && !loading,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(bill.name.ifBlank { "票据 ${idx + 1}" }, maxLines = 1)
                            }
                        }
                    }
                }

                actionMessage?.let { msg ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        InlineMessageBanner(
                            text = msg,
                            isError = msg.contains("失败") || msg.contains("无法") || msg.contains("不支持"),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        loading -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator()
                            Text("正在加载电子发票…", style = MaterialTheme.typography.bodySmall)
                        }
                        error != null -> Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(error, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = onDismiss) { Text("返回") }
                        }
                        rendered != null -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(rendered) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                                            scale = newScale
                                            offset = if (newScale > 1f) {
                                                Offset(offset.x + pan.x, offset.y + pan.y)
                                            } else {
                                                Offset.Zero
                                            }
                                        }
                                    },
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(rendered.pages.indices.toList(), key = { "page_$it" }) { pageIdx ->
                                    val bmp = rendered.pages[pageIdx]
                                    val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White,
                                        tonalElevation = 1.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                                translationX = offset.x
                                                translationY = offset.y
                                            },
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "电子票据第 ${pageIdx + 1} 页",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(aspect.coerceIn(0.4f, 2.5f))
                                                .heightIn(min = 160.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (rendered != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { saveLauncher.launch(rendered.suggestedFileName) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("另存文件")
                        }
                        Button(
                            onClick = {
                                actionMessage = WhpuTuitionInvoiceSupport.printInvoice(context, rendered)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("打印发票")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetricRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tabular(),
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
