package com.zzupocket.app.ui.campus

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.MutableContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.EventSeat
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import com.zzupocket.app.ui.components.AppTopBar
import com.zzupocket.app.ui.components.GlassCard
import com.zzupocket.app.ui.components.InlineMessageBanner
import com.zzupocket.app.ui.components.TintedIconBadge
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.zzupocket.app.data.whpu.*
import com.zzupocket.app.core.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Retained only in memory across rotation; auth URLs are never written to saved state. */
@SuppressLint("SetJavaScriptEnabled")
class CampusWebViewModel(
    context: Context,
    val service: WhpuCampusService,
    initialUrl: String? = null,
) : ViewModel() {
    private val appContext = context.applicationContext
    private val windowContext = MutableContextWrapper(context)
    private val startUrl = initialUrl?.takeIf { service.allows(it) } ?: service.entry
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var pageErrorUrl: String? = null
    var canGoBack by mutableStateOf(false)
        private set
    private var cancelViewportFix: (() -> Unit)? = null
    @Volatile private var cleared = false
    @Volatile private var navigationRevision = 0L
    var cardReady by mutableStateOf(false)
        private set
    var cardSyncing by mutableStateOf(false)
        private set
    var cardMessage by mutableStateOf<String?>(null)
        private set
    var cardSaved by mutableStateOf(false)
        private set
    var tuitionReady by mutableStateOf(false)
        private set
    var tuitionSaved by mutableStateOf(false)
        private set
    var sessionCaptured by mutableStateOf(false)
        private set
    private var autoCaptureJob: Job? = null
    private fun cancelAutoCapture() {
        autoCaptureJob?.cancel()
        autoCaptureJob = null
    }
    private fun scheduleAutoCapture(generation: Long) {
        cancelAutoCapture()
        autoCaptureJob = viewModelScope.launch {
            for (waitMs in listOf(0L, 600L, 1600L)) {
                if (waitMs > 0L) delay(waitMs)
                if (cleared || generation != navigationRevision || !cardReady || cardSyncing) return@launch
                val credentials = try {
                    readCardCredentials(generation)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: WhpuCardException) {
                    continue
                }
                if (cleared || generation != navigationRevision) return@launch
                try {
                    AppGraph.whpuCardSession.acceptIfDifferent(
                        token = credentials.token,
                        tokenType = credentials.type,
                        userAgent = webView.settings.userAgentString,
                        origin = credentials.origin,
                        isCurrent = { !cleared && generation == navigationRevision },
                    )
                    sessionCaptured = true
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@launch
                }
            }
        }
    }
    private fun scheduleTuitionAutoCapture(generation: Long) {
        cancelAutoCapture()
        autoCaptureJob = viewModelScope.launch {
            for (waitMs in listOf(0L, 600L, 1600L)) {
                if (waitMs > 0L) delay(waitMs)
                if (cleared || generation != navigationRevision || !tuitionReady || cardSyncing) return@launch
                val cookie = readTuitionCookie(generation) ?: continue
                if (cleared || generation != navigationRevision) return@launch
                try {
                    AppGraph.whpuTuitionSession.acceptIfDifferent(
                        cookieHeader = cookie,
                        userAgent = webView.settings.userAgentString,
                        isCurrent = { !cleared && generation == navigationRevision },
                    )
                    sessionCaptured = true
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@launch
                }
            }
        }
    }
    private fun cancelPendingFix() {
        cancelViewportFix?.invoke()
        cancelViewportFix = null
    }
    private fun repairViewport(view: WebView, url: String?) {
        cancelPendingFix()
        if (cleared || !view.isAttachedToWindow || url == null || !service.allows(url)) return
        val host = Uri.parse(url).host
        if (host.equals(WHPU_TUITION_HOST, ignoreCase = true)) {
            cancelViewportFix = com.zzupocket.app.ui.web.TuitionViewportFix.install(view)
            return
        }
        cancelViewportFix = com.zzupocket.app.ui.web.WebViewVhFix.install(view)
        com.zzupocket.app.ui.web.WebViewOverlayClampFix.install(view)
        if (service != WhpuCampusService.SEAT && host == "e.whpu.edu.cn") {
            view.evaluateJavascript(com.zzupocket.app.ui.web.PortalViewportFix.JS, null)
        }
    }
    val webView = WebView(windowContext).apply {
        webChromeClient = com.zzupocket.app.ui.web.SchoolWebChromeClient()
        setBackgroundColor(android.graphics.Color.WHITE)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        if (service != WhpuCampusService.SEAT) {
            settings.userAgentString = campusMobileUserAgent(settings.userAgentString)
        }
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val target = request.url.toString()
                if (service.isExternalPaymentUri(target)) {
                    loading = false
                    error = openExternalPayment(windowContext, target)
                    return true
                }
                service.httpsUpgradeUrl(target, request.method, request.isForMainFrame)?.let { upgraded ->
                    beginNavigation()
                    view.loadUrl(upgraded)
                    return true
                }
                if (service.allows(target)) {
                    val hasReferer = request.requestHeaders?.keys?.any { it.equals("Referer", ignoreCase = true) } == true
                    val referer = if (hasReferer) null else service.wechatPayReferer(view.url, target)
                    if (referer != null) {
                        beginNavigation()
                        view.loadUrl(target, mapOf("Referer" to referer))
                        return true
                    }
                    beginNavigation()
                    return false
                }
                error = "该跳转暂不支持在应用内打开（${WhpuWebPolicy.navigationOrigin(target)}）。可在浏览器中从官方入口继续。"
                loading = false
                return true
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                navigationRevision++
                cardReady = false
                tuitionReady = false
                sessionCaptured = false
                cancelAutoCapture()
                cancelPendingFix()
                if (!service.allows(url)) {
                    view.stopLoading()
                    loading = false
                    pageErrorUrl = url
                    error = "该页面暂不支持在应用内打开，请使用浏览器入口。"
                    return
                }
                // A main-document HTTP error can arrive before onPageStarted.
                if (pageErrorUrl != url) { error = null; pageErrorUrl = null }
                loading = error == null
            }
            private fun syncCardReady(view: WebView, fallbackUrl: String? = null) {
                val activeUrl = view.url ?: fallbackUrl
                cardReady = error == null && !loading && activeUrl != null && WhpuCardWebHandoff.allows(activeUrl)
                tuitionReady = service == WhpuCampusService.TUITION &&
                    error == null && !loading && activeUrl != null &&
                    WhpuTuitionWebHandoff.isAuthenticatedPage(activeUrl)
                if (cardReady && activeUrl != null) {
                    if (activeUrl.contains("/charge-app", ignoreCase = true)) {
                        WhpuCardWebHandoff.extractObservedFeeItemId(activeUrl)?.let { id ->
                            AppGraph.whpuCardSession.recordObservedFeeItem(id, view.title.orEmpty())
                        }
                    }
                    scheduleAutoCapture(navigationRevision)
                } else if (tuitionReady) {
                    scheduleTuitionAutoCapture(navigationRevision)
                } else {
                    cancelAutoCapture()
                }
            }
            override fun onPageFinished(view: WebView, url: String) {
                loading = false
                canGoBack = view.canGoBack()
                val activeUrl = view.url ?: url
                if (error == null && service.allows(activeUrl)) repairViewport(view, activeUrl)
                syncCardReady(view, url)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                navigationRevision++
                canGoBack = view.canGoBack()
                syncCardReady(view, url)
            }
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, sslError: android.net.http.SslError) {
                handler.cancel()
                loading = false
                cardReady = false
                tuitionReady = false
                pageErrorUrl = sslError.url
                error = "无法验证学校页面的安全连接，请稍后重试。"
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                if (request.isForMainFrame) {
                    loading = false
                    cardReady = false
                    tuitionReady = false
                    pageErrorUrl = request.url.toString()
                    error = "页面加载失败，请检查网络后重试。"
                }
            }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) {
                    loading = false
                    cardReady = false
                    tuitionReady = false
                    pageErrorUrl = request.url.toString()
                    error = "学校服务返回 ${response.statusCode}，可返回入口或稍后重试。"
                }
            }
        }
        addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) { repairViewport(this@apply, url) }
            override fun onViewDetachedFromWindow(v: android.view.View) { cancelPendingFix() }
        })
        // Portal pages measure their viewport during startup. Start after Compose has sized the view.
        var started = false
        addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            if (!started && right > left && bottom > top) {
                started = true
                loadUrl(startUrl)
            }
        }
    }
    private fun beginNavigation() {
        navigationRevision++
        cardReady = false
        tuitionReady = false
        sessionCaptured = false
        cancelAutoCapture()
        error = null
        pageErrorUrl = null
    }
    fun retry() { beginNavigation(); webView.reload() }
    fun home() { beginNavigation(); webView.loadUrl(service.entry) }
    fun back() { beginNavigation(); webView.goBack() }
    fun consumeCardSaved() { cardSaved = false }
    fun consumeTuitionSaved() { tuitionSaved = false }
    fun syncCard() = syncCampus(forElectricity = false)
    fun signInElectricity() = syncCampus(forElectricity = true)
    fun syncTuition() {
        if (cardSyncing || !tuitionReady) return
        cancelAutoCapture()
        cardSyncing = true
        cardMessage = null
        val generation = navigationRevision
        viewModelScope.launch {
            var revision = AppGraph.whpuTuitionSession.currentRevision()
            try {
                val cookie = readTuitionCookie(generation) ?: throw WhpuTuitionException.SessionExpired()
                if (cleared || generation != navigationRevision) throw WhpuTuitionException.SessionChanged()
                AppGraph.whpuTuitionSession.accept(
                    cookieHeader = cookie,
                    userAgent = webView.settings.userAgentString,
                    expectedRevision = revision,
                    isCurrent = { !cleared && generation == navigationRevision },
                )
                revision = AppGraph.whpuTuitionSession.currentRevision()
                AppGraph.whpuTuitionRepository.refresh { !cleared && generation == navigationRevision }
                tuitionSaved = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: WhpuTuitionException) {
                if (e is WhpuTuitionException.SessionExpired) AppGraph.whpuTuitionSession.clearIfCurrent(revision)
                cardMessage = e.message
            } catch (_: Exception) {
                cardMessage = "学费同步失败，请重试。本地缓存保留。"
            } finally {
                cardSyncing = false
            }
        }
    }
    private fun readTuitionCookie(generation: Long = navigationRevision): String? {
        if (cleared || generation != navigationRevision || !WhpuTuitionWebHandoff.isAuthenticatedPage(webView.url)) {
            return null
        }
        CookieManager.getInstance().flush()
        return WhpuTuitionWebHandoff.sanitizeCookie(
            CookieManager.getInstance().getCookie("$WHPU_TUITION_ORIGIN/wsyh/aAppPage/"),
        )
    }
    private fun syncCampus(forElectricity: Boolean) {
        if (cardSyncing || !cardReady) return
        cancelAutoCapture()
        cardSyncing = true
        cardMessage = null
        val generation = navigationRevision
        viewModelScope.launch {
            var revision = AppGraph.whpuCardSession.currentRevision()
            try {
                val credentials = readCardCredentials(generation)
                if (cleared || generation != navigationRevision) throw WhpuCardException.SessionChanged()
                AppGraph.whpuCardSession.accept(credentials.token, credentials.type, webView.settings.userAgentString,
                    origin = credentials.origin,
                    expectedRevision = revision, isCurrent = { !cleared && generation == navigationRevision })
                revision = AppGraph.whpuCardSession.currentRevision()
                val owner = if (forElectricity) AppGraph.whpuElectricityProvider.verifyOwner()
                    else AppGraph.whpuCardRepository.refresh { !cleared && generation == navigationRevision }.owner
                AppGraph.whpuCardSession.withCurrent(revision) {
                    if (cleared || generation != navigationRevision) throw WhpuCardException.SessionChanged()
                    AppGraph.whpuElectricityRepository.acceptOwner(owner)
                }
                try { com.zzupocket.app.ui.widget.Widgets.refreshAll(appContext)
                } catch (e: CancellationException) { throw e
                } catch (_: Exception) { cardMessage = "校园服务已同步，桌面组件稍后更新。" }
                cardSaved = true
            } catch (e: CancellationException) { throw e
            } catch (e: WhpuCardException) {
                if (e is WhpuCardException.SessionExpired) AppGraph.whpuCardSession.clearIfCurrent(revision)
                cardMessage = e.message
            } catch (e: WhpuElectricityException) {
                if (e is WhpuElectricityException.SessionExpired) AppGraph.whpuCardSession.clearIfCurrent(revision)
                cardMessage = e.message
            } catch (_: Exception) { cardMessage = "校园服务同步失败，请重试。本地缓存保留。"
            } finally { cardSyncing = false }
        }
    }
    internal suspend fun readCardCredentials(generation: Long = navigationRevision): WhpuCardWebHandoff.Credentials =
        suspendCancellableCoroutine { continuation ->
            if (cleared || generation != navigationRevision || !WhpuCardWebHandoff.allows(webView.url)) {
                continuation.resumeWithException(WhpuCardException.SessionChanged())
            } else webView.evaluateJavascript(WhpuCardWebHandoff.script) { value ->
                if (continuation.isActive) {
                    if (cleared || generation != navigationRevision || !WhpuCardWebHandoff.allows(webView.url)) {
                        continuation.resumeWithException(WhpuCardException.SessionChanged())
                    } else try { continuation.resume(WhpuCardWebHandoff.decodeCallback(value))
                    } catch (e: WhpuCardException) { continuation.resumeWithException(e) }
                }
            }
        }
    fun attach(context: Context): WebView {
        windowContext.baseContext = context
        (webView.parent as? ViewGroup)?.removeView(webView)
        return webView
    }
    fun detach(context: Context) {
        if (windowContext.baseContext === context) {
            cancelPendingFix()
            (webView.parent as? ViewGroup)?.removeView(webView)
            windowContext.baseContext = appContext
        }
    }
    override fun onCleared() {
        cleared = true
        cancelAutoCapture()
        cancelPendingFix()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.destroy()
        windowContext.baseContext = appContext
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusServiceScreen(
    service: WhpuCampusService,
    onBack: () -> Unit,
    onCardSaved: (() -> Unit)? = null,
    onElectricitySignedIn: (() -> Unit)? = null,
    onTuitionSaved: (() -> Unit)? = null,
    initialUrl: String? = null,
) {
    val context = LocalContext.current
    val modelKey = if (initialUrl.isNullOrBlank()) service.name else "${service.name}:${initialUrl.hashCode()}"
    val model: CampusWebViewModel = viewModel(key = modelKey, factory = viewModelFactory {
        initializer { CampusWebViewModel(context, service, initialUrl) }
    })
    var browserError by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    val supportsHandoff = onCardSaved != null || onElectricitySignedIn != null || onTuitionSaved != null
    LaunchedEffect(model.cardSaved) {
        if (model.cardSaved) { model.consumeCardSaved(); (onCardSaved ?: onElectricitySignedIn)?.invoke() }
    }
    LaunchedEffect(model.tuitionSaved) {
        if (model.tuitionSaved) { model.consumeTuitionSaved(); onTuitionSaved?.invoke() }
    }
    BackHandler(model.canGoBack) { model.back() }
    DisposableEffect(model, context) {
        onDispose { model.detach(context) }
    }
    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text("${service.title}说明") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(service.instruction, style = MaterialTheme.typography.bodyMedium)
                    if (supportsHandoff) {
                        Text(
                            text = when {
                                onTuitionSaved != null ->
                                    "登录门户后选择“学生网上缴费系统”，进入后会自动保存登录态，也可点击顶部按钮立即同步学费与缴费记录，或直接在此完成微信缴费。"
                                onElectricitySignedIn != null ->
                                    "登录门户后选择“虚拟校园卡”，进入后会自动保存登录态，也可点击顶部提示条直接返回电费。"
                                else ->
                                    "登录门户后选择“虚拟校园卡”，进入后会自动保存登录态，也可点击顶部提示条手动同步余额与账单。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHelpDialog = false }) { Text("知道了") } },
        )
    }
    val topSubtitle = when {
        model.sessionCaptured && onTuitionSaved != null -> "已保存缴费登录态，可同步或直接微信缴费"
        model.sessionCaptured -> "已自动保存登录态，可直接返回"
        model.tuitionReady && onTuitionSaved != null -> "已进入网上缴费系统，可同步学费数据"
        model.cardReady && onElectricitySignedIn != null -> "已进入虚拟校园卡，可返回电费"
        model.cardReady && onCardSaved != null -> "已进入虚拟校园卡，可同步余额"
        onTuitionSaved != null -> "在门户选择“学生网上缴费系统”"
        supportsHandoff -> "在门户选择“虚拟卡”后自动保存登录态"
        else -> null
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = service.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        topSubtitle?.let { hint ->
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (model.sessionCaptured) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = model::retry) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "重试")
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("返回入口") },
                                leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    model.home()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("在浏览器打开") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    browserError = openCampusBrowser(context, service.entry)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("使用说明") },
                                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    showHelpDialog = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            (browserError ?: model.error ?: model.cardMessage)?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                browserError = null
                                model.retry()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) { Text("重试") }
                    }
                }
            }
            if ((onCardSaved != null || onElectricitySignedIn != null) && model.cardReady) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (model.sessionCaptured) {
                                "登录态已保存，可直接返回或点右侧同步"
                            } else {
                                "已进入虚拟校园卡"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (onCardSaved != null) {
                            Button(
                                onClick = model::syncCard,
                                enabled = !model.cardSyncing,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Text(
                                    text = if (model.cardSyncing) "正在同步…" else "同步余额与账单",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                        if (onElectricitySignedIn != null) {
                            Button(
                                onClick = model::signInElectricity,
                                enabled = !model.cardSyncing,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Text(
                                    text = if (model.cardSyncing) "正在验证…" else "完成登录，返回电费",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
            if (onTuitionSaved != null && model.tuitionReady) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (model.sessionCaptured) {
                                "登录态已保存，可点右侧同步或继续微信缴费"
                            } else {
                                "已进入学生网上缴费系统"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = model::syncTuition,
                            enabled = !model.cardSyncing,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Text(
                                text = if (model.cardSyncing) "正在同步…" else "同步学费与记录",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = {
                model.attach(context)
            })
        }
    }
}

internal fun openCampusBrowser(context: Context, url: String): String? = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    null
} catch (_: ActivityNotFoundException) { "没有可打开该页面的浏览器。" }

internal fun openExternalPayment(context: Context, url: String): String? = try {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    null
} catch (_: ActivityNotFoundException) {
    "未检测到微信，请先安装微信或在浏览器中完成充值。"
} catch (_: SecurityException) {
    "无法拉起微信支付，可在浏览器中继续充值。"
}

@Composable
fun LibraryServicesScreen(onBack: () -> Unit, onSeat: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { AppTopBar(title = "图书馆", onBack = onBack, centered = true) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TintedIconBadge(icon = Icons.Rounded.LocalLibrary)
                        Spacer(Modifier.width(12.dp))
                        Text("图书借阅", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "打开学校书目检索系统，使用图书馆账号登录后查看当前借阅与到期情况。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { error = openCampusBrowser(context, LIBRARY_ENTRY) },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("在浏览器打开图书借阅")
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TintedIconBadge(icon = Icons.Rounded.EventSeat)
                        Spacer(Modifier.width(12.dp))
                        Text("座位预约", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "进入学校超星预约页面，选择校区、阅览室和使用时间。预约、取消和签到均由本人操作。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onSeat,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("打开座位预约")
                    }
                }
            }

            error?.let { InlineMessageBanner(text = it, isError = true) }
        }
    }
}
