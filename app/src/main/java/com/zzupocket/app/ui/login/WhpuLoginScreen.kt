package com.zzupocket.app.ui.login

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.zzupocket.app.ui.components.WhpuTermSelector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zzupocket.app.core.AppGraph
import com.zzupocket.app.core.WeekSource
import com.zzupocket.app.data.whpu.*
import com.zzupocket.app.ui.widget.Widgets
import com.zzupocket.app.ui.components.WeekStartWheelDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import android.webkit.WebStorage
import kotlinx.coroutines.launch
import java.time.LocalDate

/** School-owned sign-in UI. No password field, JavaScript bridge or credential logging in the app. */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WhpuLoginScreen(
    onBack: () -> Unit,
    onImported: () -> Unit,
    signInOnly: Boolean = false,
    queryName: String = "成绩查询",
    initialEntry: WhpuLoginEntry = WhpuLoginEntry.CAS,
    webViewFactory: (android.content.Context) -> WebView = { WebView(it) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loginEntry by rememberSaveable { mutableStateOf(initialEntry) }
    var academicPage by remember { mutableStateOf(false) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var pageErrorUrl by remember { mutableStateOf<String?>(null) }
    var host by remember { mutableStateOf(android.net.Uri.parse(loginEntry.url).host ?: "cas.whpu.edu.cn") }
    var message by remember { mutableStateOf(if (signInOnly) "推荐使用统一身份认证登录，也可切换教学服务管理平台；完成后返回${queryName}并刷新。" else "推荐使用统一身份认证登录，也可切换教学服务管理平台；进入教务页后点击“同步到课表”。") }
    var busy by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf(false) }
    var syncJob by remember { mutableStateOf<Job?>(null) }
    var accountChange by remember { mutableStateOf<WhpuAcademicException.AccountChangeRequired?>(null) }
    var pendingSemesterId by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickerInitial by rememberSaveable { mutableStateOf(WhpuCalendar.today().toString()) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var controlsExpanded by rememberSaveable { mutableStateOf(false) }
    var confirmClearSession by rememberSaveable { mutableStateOf(false) }
    var cancelViewportFix by remember { mutableStateOf<(() -> Unit)?>(null) }
    val controlsMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.42f
    var year by rememberSaveable { mutableIntStateOf(WhpuCalendar.today().let { if (it.monthValue >= 9) it.year else it.year - 1 }) }
    var termCode by rememberSaveable { mutableStateOf("3") }
    val term = WhpuTerm(year, termCode)
    fun beginPageLoad() {
        academicPage = false
        pageError = null
        pageErrorUrl = null
    }
    fun startSync(replaceAccount: Boolean = false, legacyAccount: WhpuAccountId? = null) {
        val selectedTerm = term
        val view = webView ?: return
        if (!WhpuWebPolicy.isAcademic(view.url.orEmpty())) { message = "请先返回教务系统页面。"; return }
        AppGraph.whpuSessionManager.acceptBrowserSession(
            CookieManager.getInstance().getCookie(WhpuWebPolicy.SCHEDULE), view.settings.userAgentString,
            CookieManager.getInstance().getCookie(WhpuWebPolicy.GRADES),
            CookieManager.getInstance().getCookie(WhpuWebPolicy.EXAMS),
        )
        busy = true
        imported = false
        message = "正在读取并保存课表…"
        syncJob = scope.launch {
            try {
                val schedule = AppGraph.whpuImportCoordinator.import(selectedTerm, replaceAccount, legacyAccount)
                syncJob = null // The complete snapshot is committed; subsequent date setup is a separate step.
                val previous = AppGraph.uiPrefsStore.weekSettings(selectedTerm.semesterId)
                pickerInitial = (previous.weekOneStart
                    ?: AppGraph.scheduleRepository.semester(selectedTerm.semesterId)?.startDate
                    ?: WhpuCalendar.today()).toString()
                imported = true
                message = "已保存 ${schedule.courses.size} 条排课和 ${schedule.practice.size} 条实践安排，可离线查看。"
                runCatching { Widgets.refreshAll(context) }
                pendingSemesterId = selectedTerm.semesterId
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuAcademicException.AccountChangeRequired) {
                accountChange = e
                message = "尚未替换本机课表，原缓存保留。"
            } catch (e: Exception) {
                message = when (e) {
                    is WhpuAcademicException.SessionExpired -> "登录尚未完成或会话已过期，请返回学校页面重新登录。原缓存保留。"
                    is WhpuAcademicException.SessionChanged -> "登录状态已变化，请使用当前账号重新同步。原缓存保留。"
                    is WhpuAcademicException.MissingAccount -> "学校响应缺少账号标识，暂不能核对课表归属。原缓存保留。"
                    is WhpuAcademicException.Forbidden -> "学校拒绝了同步请求，请稍后重试。原缓存保留。"
                    is WhpuAcademicException.Network -> "网络连接失败，请稍后重试。原缓存保留。"
                    is WhpuAcademicException.Http -> "学校服务暂不可用（${e.code}）。原缓存保留。"
                    is WhpuAcademicException.Parse -> "课表格式暂不支持。原缓存保留。"
                    else -> "课表保存失败，请稍后重试。原缓存保留。"
                }
            } finally { busy = false }
        }
    }
    accountChange?.let { change ->
        WhpuAccountChangeDialog(change.legacyCache, onConfirm = { accountChange = null; startSync(true) },
            onDismiss = { accountChange = null }, onBindLegacy = change.account?.let { account ->
                { accountChange = null; startSync(legacyAccount = account) }
            })
    }
    DisposableEffect(Unit) {
        onDispose {
            syncJob?.cancel()
            cancelViewportFix?.invoke()
            cancelViewportFix = null
            val view = webView
            webView = null
            view?.stopLoading()
            view?.destroy()
        }
    }
    pendingSemesterId?.let { semesterId ->
        WeekStartWheelDialog(
            initialDate = LocalDate.parse(pickerInitial), saving = busy, error = dateError,
            onConfirm = { monday ->
                busy = true
                dateError = null
                scope.launch {
                    try {
                        val previous = AppGraph.uiPrefsStore.weekSettings(semesterId)
                        AppGraph.uiPrefsStore.saveWeekSettings(semesterId,
                            previous.copy(weekOneStart = monday, startDay = com.zzupocket.app.core.WeekStartDay.MONDAY,
                                confirmed = true, source = WeekSource.USER))
                        runCatching { Widgets.refreshAll(context) }
                        pendingSemesterId = null
                        onImported()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        dateError = "日期保存失败，请重试。课表已保存在本机。"
                    } finally { busy = false }
                }
            },
        )
    }

    if (confirmClearSession) AlertDialog(
        onDismissRequest = { confirmClearSession = false },
        title = { Text("清除应用内网页登录状态？") },
        text = { Text("这会清除本应用所有内置网页的登录状态，包括教务、校园卡和座位预约，之后需要重新登录。离线课表、成绩、考试、日程和设置保留；外部浏览器不受影响。") },
        dismissButton = { TextButton(onClick = { confirmClearSession = false }) { Text("取消") } },
        confirmButton = { TextButton(onClick = {
            confirmClearSession = false
            busy = true
            beginPageLoad()
            webView?.stopLoading()
            AppGraph.whpuSessionManager.clear()
            imported = false
            scope.launch {
                AppGraph.whpuCardSession.clear()
                AppGraph.whpuTuitionSession.clear()
                WebStorage.getInstance().deleteAllData()
                CookieManager.getInstance().removeAllCookies {
                    CookieManager.getInstance().flush()
                    webView?.clearHistory()
                    webView?.loadUrl(loginEntry.url)
                    busy = false
                    message = "已清除应用内全部网页登录状态，本地缓存保留。"
                }
            }
        }) { Text("清除登录状态") } },
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (signInOnly) "学校登录" else "登录与课表同步",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!signInOnly) {
                            Text(
                                text = "$year—${year + 1} · ${if (termCode == "3") "第一学期" else "第二学期"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (signInOnly) {
                        TextButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("返回$queryName")
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    TextButton(
                        onClick = { controlsExpanded = !controlsExpanded },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (busy) "正在同步…" else if (signInOnly) "登录操作" else "同步操作",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = if (controlsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            AnimatedVisibility(
                visible = controlsExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier
                            .heightIn(max = controlsMaxHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!signInOnly) WhpuTermSelector(term, enabled = !busy, onSelect = { year = it.year; termCode = it.code })
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(enabled = !busy && (signInOnly || academicPage), onClick = {
                                if (signInOnly) onImported() else startSync()
                            }) {
                                Text(if (signInOnly) "返回${queryName}" else if (busy) "同步中…" else "同步到课表")
                            }
                            if (syncJob?.isActive == true) OutlinedButton(onClick = {
                                syncJob?.cancel()
                                message = "已取消同步，原缓存保留。"
                            }) { Text("取消同步") }
                            if (imported) FilledTonalButton(onClick = onImported) { Text("查看课表") }
                            OutlinedButton(enabled = !busy, onClick = { confirmClearSession = true }) {
                                Text("清除网页登录态 / 换账号")
                            }
                            TextButton(enabled = !busy, onClick = {
                                message = "正在返回教务系统，已保留学校登录状态。"
                                beginPageLoad()
                                webView?.loadUrl(WhpuWebPolicy.LOGIN)
                            }) { Text("返回教务") }
                        }
                        Text("学校页面：$host", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    WhpuLoginEntry.entries.forEach { entry ->
                        val selected = loginEntry == entry
                        Surface(
                            selected = selected,
                            onClick = {
                                if (busy) return@Surface
                                loginEntry = entry
                                beginPageLoad()
                                host = android.net.Uri.parse(entry.url).host.orEmpty()
                                webView?.stopLoading()
                                webView?.loadUrl(entry.url)
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = entry.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            pageError?.let { error ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                beginPageLoad()
                                webView?.loadUrl(loginEntry.url)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) { Text("重试") }
                    }
                }
            }
            AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { ctx ->
                webViewFactory(ctx).apply {
                    webChromeClient = com.zzupocket.app.ui.web.SchoolWebChromeClient()
                    setBackgroundColor(android.graphics.Color.WHITE)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val secureReturn = WhpuWebPolicy.academicHttpsRedirect(
                                request.url.toString(), request.method, request.isForMainFrame,
                            )
                            if (secureReturn != null) {
                                beginPageLoad()
                                message = "正在通过 HTTPS 返回教务系统…"
                                view.loadUrl(secureReturn)
                                return true
                            }
                            val allowed = WhpuWebPolicy.allows(request.url.toString())
                            if (!allowed && request.isForMainFrame) {
                                academicPage = false
                                pageErrorUrl = request.url.toString()
                                pageError = "登录跳转暂未支持：${WhpuWebPolicy.navigationOrigin(request.url.toString())}。已有缓存保留。"
                            }
                            if (allowed && request.isForMainFrame) beginPageLoad()
                            return !allowed
                        }
                        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                            cancelViewportFix?.invoke()
                            cancelViewportFix = null
                            if (syncJob?.isActive == true) {
                                syncJob?.cancel()
                                message = "学校页面已跳转，本次同步已取消，原缓存保留。"
                            }
                            academicPage = false
                            // WebView can report a main-document HTTP error before onPageStarted.
                            if (pageErrorUrl != url) { pageError = null; pageErrorUrl = null }
                            if (!WhpuWebPolicy.allows(url)) { view.stopLoading(); return }
                            host = android.net.Uri.parse(url).host.orEmpty()
                        }
                        override fun onPageFinished(view: WebView, url: String) {
                            academicPage = pageError == null && url == view.url && WhpuWebPolicy.isAcademic(url)
                            if (pageError == null && WhpuWebPolicy.allows(url)) {
                                cancelViewportFix?.invoke()
                                cancelViewportFix = com.zzupocket.app.ui.web.WebViewVhFix.install(view)
                                com.zzupocket.app.ui.web.WebViewOverlayClampFix.install(view)
                            }
                            if (academicPage && message == "正在通过 HTTPS 返回教务系统…") {
                                message = if (signInOnly) "已返回教务页面。登录完成后返回${queryName}并刷新。" else "已返回教务页面。完成学校登录后点击“同步到课表”，导入成功后再设置日期。"
                            }
                        }
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) {
                                academicPage = false
                                pageErrorUrl = request.url.toString()
                                pageError = "学校页面暂时无法加载，请稍后重试。已有缓存保留。"
                            }
                        }
                        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                            if (request.isForMainFrame) {
                                academicPage = false
                                pageErrorUrl = request.url.toString()
                                pageError = "学校页面返回 ${response.statusCode}，请稍后重试。已有缓存保留。"
                            }
                        }
                    }
                    webView = this
                    loadUrl(loginEntry.url)
                }
            })
        }
    }
}
