package com.zzupocket.app.ui.campus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.data.whpu.WhpuCard
import com.zzupocket.app.data.whpu.WhpuCardException
import com.zzupocket.app.data.whpu.WhpuCardOwner
import com.zzupocket.app.data.whpu.WhpuCardTotals
import com.zzupocket.app.data.whpu.WhpuCardTransaction
import com.zzupocket.app.data.whpu.WhpuCalendar
import com.zzupocket.app.data.whpu.cardDateTime
import com.zzupocket.app.data.whpu.cardMoney
import com.zzupocket.app.data.whpu.totals
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.EmptyStateCard
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.SectionHeader
import com.zzupocket.app.ui.components.SharedKeys
import com.zzupocket.app.ui.components.TintedIconBadge
import com.zzupocket.app.ui.components.sharedBoundsIfAvailable
import com.zzupocket.app.ui.theme.LocalIsDarkTheme
import com.zzupocket.app.ui.theme.tabular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class WhpuCardViewModel : ViewModel() {
    private val repo = AppGraph.whpuCardRepository
    val cache = repo.observeCurrent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                val result = repo.refresh()
                message = "已保存 ${result.transactions.size} 条流水"
                refreshWidgets()
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuCardException) {
                message = e.message
            } catch (_: Exception) {
                message = "查询失败，本地缓存保留。"
            } finally {
                busy = false
            }
        }
    }

    fun select(owner: WhpuCardOwner, account: String) {
        viewModelScope.launch {
            try {
                repo.selectCard(owner, account)
                refreshWidgets()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "卡片已变化，请重新选择。"
            }
        }
    }

    private suspend fun refreshWidgets() {
        try {
            AppGraph.appContextOrNull()?.let { com.zzupocket.app.ui.widget.Widgets.refreshAll(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "校园卡已保存，桌面组件稍后更新。"
        }
    }
}

private data class CardTxGroup(
    val dateLabel: String,
    val items: List<WhpuCardTransaction>,
)

@Composable
fun WhpuCardScreen(
    onBack: () -> Unit,
    onLogin: () -> Unit,
    model: WhpuCardViewModel = viewModel(),
) {
    val cache by model.cache.collectAsStateWithLifecycle()
    val current = cache
    val card = current?.selectedCard
    val totals = remember(current) { current?.totals() }
    val groupedRows = remember(current, card?.account) {
        val sorted = card?.let { current.transactionsFor(it.account) }
            .orEmpty()
            .sortedByDescending { it.displayedAt }
        groupTransactionsByDate(sorted)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "校园卡",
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
            if (current != null && current.cards.size > 1) {
                item(key = "card_switcher") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        current.cards.forEach { candidate ->
                            FilterChip(
                                selected = card?.account == candidate.account,
                                onClick = { model.select(current.owner, candidate.account) },
                                label = {
                                    Text("${candidate.name.ifBlank { "校园卡" }} · 尾号 ${candidate.account.takeLast(4)}")
                                },
                            )
                        }
                    }
                }
            }

            if (current != null && card != null) {
                item(key = "card_hero") {
                    PhysicalCampusCardHero(
                        card = card,
                        totals = totals,
                        fetchedAt = current.fetchedAt,
                        modifier = Modifier.sharedBoundsIfAvailable(SharedKeys.CAMPUS_CARD),
                    )
                }
            }

            item(key = "actions") {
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
                            Text(if (model.busy) "正在刷新…" else "刷新余额")
                        }
                        OutlinedButton(
                            onClick = onLogin,
                            enabled = !model.busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("学校登录 / 充值")
                        }
                    }
                    model.message?.let { msg ->
                        InlineMessageBanner(
                            text = msg,
                            isError = msg.contains("失败") || msg.contains("失效") || msg.contains("过期"),
                        )
                    }
                }
            }

            if (current == null) {
                item(key = "empty") {
                    Box(Modifier.sharedBoundsIfAvailable(SharedKeys.CAMPUS_CARD)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.CreditCard,
                            title = "尚未同步校园卡",
                            description = "在学校网页完成登录，选择“虚拟校园卡”，再点击“同步余额与账单”。",
                            action = {
                                Button(onClick = onLogin, shape = RoundedCornerShape(14.dp)) {
                                    Text("前往学校登录")
                                }
                            },
                        )
                    }
                }
            } else if (card == null) {
                item(key = "no_card") {
                    Box(Modifier.sharedBoundsIfAvailable(SharedKeys.CAMPUS_CARD)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.CreditCard,
                            title = "未检测到校园卡",
                            description = "学校当前未返回校园卡信息，可前往官方网页核对。",
                        )
                    }
                }
            } else {
                item(key = "tx_header") {
                    SectionHeader(
                        title = "交易账单 · 北京时间",
                        trailing = {
                            Text(
                                text = "共 ${groupedRows.sumOf { it.items.size }} 笔",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
                if (groupedRows.isEmpty()) {
                    item(key = "tx_empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.AccountBalanceWallet,
                            title = "暂无流水",
                            description = "当前选中校园卡下还没有记录到交易明细。",
                        )
                    }
                } else {
                    groupedRows.forEach { group ->
                        item(key = "day_${group.dateLabel}") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = group.dateLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        group.items.forEachIndexed { idx, row ->
                                            TransactionRow(
                                                row = row,
                                                showDivider = idx < group.items.lastIndex,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhysicalCampusCardHero(
    card: WhpuCard,
    totals: WhpuCardTotals?,
    fetchedAt: Long,
    modifier: Modifier = Modifier,
) {
    val dark = LocalIsDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val gradient = remember(primary, dark) {
        if (dark) {
            Brush.linearGradient(
                listOf(
                    lerp(Color(0xFF141824), primary, 0.14f),
                    lerp(Color(0xFF1A1F33), primary, 0.34f),
                    lerp(Color(0xFF111520), primary, 0.22f),
                ),
            )
        } else {
            Brush.linearGradient(
                listOf(
                    lerp(Color(0xFF17262A), primary, 0.45f),
                    lerp(Color(0xFF1E3A3D), primary, 0.65f),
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
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "武汉轻工大学 · ${card.name.ifBlank { "校园卡" }}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (card.account.length >= 4) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = "•••• ${card.account.takeLast(4)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "¥ ${cardMoney(card.balanceFen)}",
                        style = MaterialTheme.typography.displaySmall.tabular(),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    totals?.let { t ->
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = "今日支出 ¥ ${cardMoney(t.todaySpendFen)} · 入账 ¥ ${cardMoney(t.todayIncomeFen)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                Text(
                    text = "本地缓存 · 更新于 ${cardDateTime(fetchedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.62f),
                )
            }
        }
    }
}

@Composable
private fun TransactionRow(
    row: WhpuCardTransaction,
    showDivider: Boolean,
) {
    val dark = LocalIsDarkTheme.current
    val isIncome = row.amountFen > 0
    val title = row.summary.ifBlank { "校园卡交易" }
    val icon = remember(title, isIncome) {
        when {
            isIncome -> Icons.Rounded.AccountBalanceWallet
            title.contains("餐") || title.contains("食堂") || title.contains("饮") -> Icons.Rounded.Restaurant
            else -> Icons.Rounded.ShoppingBag
        }
    }
    val incomeColor = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val timeText = remember(row.displayedAt) {
        TIME_ONLY_FMT.format(Instant.ofEpochMilli(row.displayedAt))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TintedIconBadge(
                icon = icon,
                tint = if (isIncome) incomeColor else MaterialTheme.colorScheme.primary,
                size = 36.dp,
                iconSize = 18.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = (if (isIncome) "+" else "") + cardMoney(row.amountFen),
                style = MaterialTheme.typography.titleMedium.tabular(),
                fontWeight = FontWeight.SemiBold,
                color = if (isIncome) incomeColor else MaterialTheme.colorScheme.onSurface,
            )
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

private val TIME_ONLY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(WhpuCalendar.zone)
private val DAY_LABEL_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")

private fun groupTransactionsByDate(sorted: List<WhpuCardTransaction>): List<CardTxGroup> {
    if (sorted.isEmpty()) return emptyList()
    val today = WhpuCalendar.today()
    val yesterday = today.minusDays(1)
    return sorted.groupBy { tx ->
        Instant.ofEpochMilli(tx.displayedAt).atZone(WhpuCalendar.zone).toLocalDate()
    }.map { (date, list) ->
        val label = when (date) {
            today -> "今天"
            yesterday -> "昨天"
            else -> if (date.year == today.year) DAY_LABEL_FMT.format(date) else "${date.year}年${DAY_LABEL_FMT.format(date)}"
        }
        CardTxGroup(label, list)
    }
}
