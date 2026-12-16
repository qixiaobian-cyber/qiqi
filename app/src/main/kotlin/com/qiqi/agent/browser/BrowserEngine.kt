package com.qiqi.agent.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * 承载浏览器的 WebView。
 *
 * 为什么不用 HTTP 抓取：大量页面依赖 JS 渲染，纯 HTTP 拿到的是空壳。
 * WebView 能跑完整渲染流程，还能执行 JS 来读取结构、点击元素。
 *
 * 每个标签页一个 WebView，工具操作的是当前标签页。面板打开时把当前
 * 标签页挂进容器，切标签就是换挂哪一个，页面状态都留在各自实例里。
 *
 * 所有 WebView 操作必须在主线程，而工具在后台协程执行，所以这里用
 * 主线程 Handler 做调度。
 */
class BrowserEngine(
    private val context: Context,
    private val preferences: () -> BrowserSettings = { BrowserSettings() },
    private val onVisited: (url: String, title: String) -> Unit = { _, _ -> },
) {

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 面板里的容器。为空表示面板没开，WebView 处于隐藏状态。 */
    private var host: ViewGroup? = null

    private val tabs = mutableListOf<Tab>()
    private var active: Tab? = null

    private val _page = MutableStateFlow(BrowserPage())
    val page: StateFlow<BrowserPage> = _page.asStateFlow()

    /** 建 WebView 时用的 UA，用来判断设置变了没有。 */
    private var appliedUserAgent: String = ""

    private class Tab(val id: String, val view: WebView) {
        @Volatile var url: String = ""
        @Volatile var title: String = ""
        @Volatile var loading: Boolean = false
        @Volatile var hasPage: Boolean = false

        /** 最近一次主文档加载的错误。open() 据此返回失败而不是假装成功。 */
        @Volatile var error: String? = null

        /** 正在等 open() 的页面加载完成。 */
        @Volatile var pendingLatch: CountDownLatch? = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(): Tab {
        val view = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
        }
        val agent = preferences().userAgent
        view.settings.userAgentString = agent
        appliedUserAgent = agent

        val tab = Tab(UUID.randomUUID().toString(), view)
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(web: WebView?, url: String?, favicon: Bitmap?) {
                tab.error = null
                tab.url = url.orEmpty()
                tab.loading = true
                tab.hasPage = true
                publish()
            }

            override fun onPageFinished(web: WebView?, url: String?) {
                tab.url = url.orEmpty().ifBlank { tab.url }
                tab.title = web?.title.orEmpty().ifBlank { tab.title }
                tab.loading = false
                tab.hasPage = true
                publish()
                tab.pendingLatch?.countDown()
                if (tab.url.startsWith("http")) onVisited(tab.url, tab.title)
            }

            override fun doUpdateVisitedHistory(web: WebView?, url: String?, isReload: Boolean) {
                publish()
            }

            override fun onReceivedError(
                web: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                // 子资源失败很常见（统计脚本、被墙的 CDN），不能当成整页失败
                if (request?.isForMainFrame != true) return
                tab.error = error?.description?.toString().orEmpty().ifBlank { "加载失败" }
                tab.loading = false
                publish()
                tab.pendingLatch?.countDown()
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(web: WebView?, title: String?) {
                tab.title = title.orEmpty().ifBlank { tab.title }
                publish()
            }
        }
        tabs += tab
        return tab
    }

    /** 当前标签页；一个都没有就新建一个。 */
    private fun ensureActiveTab(): Tab {
        active?.let { return it }
        val tab = createTab()
        active = tab
        mountIfNeeded()
        publish()
        return tab
    }

    /** 把当前标签页挂进面板容器；已经挂在别处就先摘下来。 */
    private fun mountIfNeeded() {
        val target = host ?: return
        val view = active?.view ?: return
        if (view.parent === target) return
        (view.parent as? ViewGroup)?.removeView(view)
        target.addView(view, ViewGroup.LayoutParams(-1, -1))
    }

    /** 把当前标签页从面板容器摘下，不销毁。 */
    private fun unmount() {
        val view = active?.view ?: return
        (view.parent as? ViewGroup)?.removeView(view)
    }

    /** 只允许在主线程调用：要读 WebView 的 canGoBack。 */
    private fun publish() {
        val current = active
        _page.update {
            BrowserPage(
                url = current?.url.orEmpty(),
                title = current?.title.orEmpty(),
                loading = current?.loading == true,
                hasPage = current?.hasPage == true,
                canGoBack = current?.view?.canGoBack() == true,
                tabs = tabs.map { tab -> BrowserTabInfo(tab.id, tab.title, tab.url) },
                activeTabId = current?.id.orEmpty(),
            )
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    /** 面板打开时调用。 */
    fun attach(target: ViewGroup) = onMain {
        host = target
        mountIfNeeded()
    }

    /** 面板关闭时调用。只摘下，不销毁，页面状态留给下次打开。 */
    fun detach() = onMain {
        host = null
        unmount()
    }

    fun reload() = onMain { active?.view?.reload() }

    fun stopLoading() = onMain {
        val tab = active ?: return@onMain
        tab.view.stopLoading()
        // stopLoading 之后不一定还会回调 onPageFinished，进度得自己收
        tab.loading = false
        publish()
        tab.pendingLatch?.countDown()
    }

    /** 后退一页；没有可退的返回 false。 */
    suspend fun goBack(): Boolean = suspendCancellableCoroutine { continuation ->
        mainHandler.post {
            val view = active?.view
            val moved = view?.canGoBack() == true
            if (moved) view?.goBack()
            if (continuation.isActive) continuation.resume(moved)
        }
    }

    /** 新建标签页并切过去；传了 url 就顺便加载。返回新标签页 id。 */
    suspend fun newTab(url: String? = null): String = suspendCancellableCoroutine { continuation ->
        mainHandler.post {
            val tab = createTab()
            unmount()
            active = tab
            mountIfNeeded()
            publish()
            if (!url.isNullOrBlank()) runCatching { tab.view.loadUrl(url) }
            if (continuation.isActive) continuation.resume(tab.id)
        }
    }

    fun selectTab(id: String) = onMain {
        val tab = tabs.firstOrNull { it.id == id } ?: return@onMain
        if (tab === active) return@onMain
        unmount()
        active = tab
        mountIfNeeded()
        publish()
    }

    fun closeTab(id: String) = onMain {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return@onMain
        val tab = tabs.removeAt(index)
        (tab.view.parent as? ViewGroup)?.removeView(tab.view)
        runCatching { tab.view.destroy() }
        if (tab === active) {
            active = tabs.getOrNull(index.coerceAtMost(tabs.lastIndex))
            mountIfNeeded()
        }
        publish()
    }

    /**
     * 让 UA 改动立刻生效。
     *
     * WebView 的 UA 可以随时改，只影响之后的请求，所以要重载一次当前页面。
     */
    fun refreshUserAgent() {
        val desired = preferences().userAgent
        if (desired == appliedUserAgent) return
        onMain {
            appliedUserAgent = desired
            tabs.forEach { tab ->
                tab.view.settings.userAgentString = desired
                tab.view.reload()
            }
        }
    }

    /**
     * 清掉所有站点的 Cookie、本地存储与缓存。
     *
     * 三样东西分属不同 API，缺一个都会出现「清了还是要登录」或「清了还占空间」。
     */
    suspend fun clearSiteData(): Result<Unit> = suspendCancellableCoroutine { continuation ->
        mainHandler.post {
            val result = runCatching {
                tabs.forEach { tab ->
                    tab.view.clearCache(true)
                    tab.view.clearFormData()
                    tab.view.clearHistory()
                }
                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                android.webkit.CookieManager.getInstance().flush()
                android.webkit.WebStorage.getInstance().deleteAllData()
            }
            if (continuation.isActive) continuation.resume(result)
        }
    }

    /** 打开 URL 并等待页面加载完成。没有标签页就先建一个。 */
    suspend fun open(url: String, timeoutMs: Long = 30_000): Result<String> =
        suspendCancellableCoroutine { continuation ->
            mainHandler.post {
                val tab = ensureActiveTab()
                val latch = CountDownLatch(1)
                tab.pendingLatch = latch
                runCatching { tab.view.loadUrl(url) }.onFailure { error ->
                    tab.pendingLatch = null
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(error))
                    }
                    return@post
                }

                // 用后台线程等加载完成，避免阻塞主线程
                Thread {
                    val finished = runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
                        .getOrDefault(false)
                    if (!continuation.isActive) return@Thread
                    val error = tab.error
                    when {
                        !finished -> continuation.resume(
                            Result.failure(IllegalStateException("页面加载超时（${timeoutMs}ms）")),
                        )
                        error != null -> continuation.resume(
                            Result.failure(IllegalStateException("打开失败：$error")),
                        )
                        else -> continuation.resume(Result.success(tab.url.ifBlank { url }))
                    }
                }.apply { isDaemon = true }.start()
            }
        }

    /** 在页面里执行 JS 并返回结果字符串。 */
    suspend fun evaluate(script: String): Result<String> = suspendCancellableCoroutine { continuation ->
        mainHandler.post {
            val view = active?.view
            if (view == null) {
                if (continuation.isActive) continuation.resume(Result.failure(IllegalStateException("还没有打开任何页面")))
                return@post
            }
            view.evaluateJavascript(script) { result ->
                if (continuation.isActive) {
                    continuation.resume(Result.success(unquoteJsString(result)))
                }
            }
        }
    }

    /** 提取正文。优先用可读性启发式，退化到 body.innerText。 */
    suspend fun extractText(): Result<String> {
        val script = """
            (function() {
              var junk = document.querySelectorAll('script,style,noscript,svg,iframe');
              for (var i = 0; i < junk.length; i++) junk[i].remove();
              var main = document.querySelector('article') || document.querySelector('main') || document.body;
              if (!main) return '';
              var text = main.innerText || '';
              return text.replace(/\n{3,}/g, '\n\n').trim();
            })()
        """.trimIndent()
        return evaluate(script)
    }

    /**
     * 列出可交互元素，带编号。
     *
     * 与手机操控的 SoM 是同一个思路：给模型编号而不是让它猜坐标，
     * 它只需回答「点第几个」。
     */
    suspend fun listInteractive(limit: Int = 60): Result<List<ElementRef>> {
        val script = """
            (function() {
              var sel = 'a,button,input,textarea,select,[role=button],[onclick]';
              var nodes = Array.prototype.slice.call(document.querySelectorAll(sel));
              var out = [];
              for (var i = 0; i < nodes.length && out.length < $limit; i++) {
                var el = nodes[i];
                var r = el.getBoundingClientRect();
                if (r.width < 4 || r.height < 4) continue;
                if (r.bottom < 0 || r.top > window.innerHeight) continue;
                var label = (el.innerText || el.value || el.placeholder || el.getAttribute('aria-label') || '').trim();
                out.push({
                  index: out.length + 1,
                  tag: el.tagName.toLowerCase(),
                  type: el.type || '',
                  label: label.substring(0, 60),
                  x: Math.round(r.left + r.width / 2),
                  y: Math.round(r.top + r.height / 2)
                });
              }
              return JSON.stringify(out);
            })()
        """.trimIndent()

        return evaluate(script).mapCatching { raw ->
            if (raw.isBlank() || raw == "null") return@mapCatching emptyList()
            val array = runCatching {
                Json.parseToJsonElement(raw).jsonArray
            }.getOrElse { return@mapCatching emptyList() }
            array.mapNotNull { element ->
                val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                ElementRef(
                    index = obj["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return@mapNotNull null,
                    tag = obj["tag"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    x = obj["x"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    y = obj["y"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                )
            }
        }
    }

    /** 点击第 n 个可交互元素。 */
    suspend fun clickElement(index: Int): Result<String> {
        val script = """
            (function() {
              var sel = 'a,button,input,textarea,select,[role=button],[onclick]';
              var nodes = Array.prototype.slice.call(document.querySelectorAll(sel));
              var visible = [];
              for (var i = 0; i < nodes.length; i++) {
                var r = nodes[i].getBoundingClientRect();
                if (r.width < 4 || r.height < 4) continue;
                if (r.bottom < 0 || r.top > window.innerHeight) continue;
                visible.push(nodes[i]);
              }
              var el = visible[$index - 1];
              if (!el) return 'NOT_FOUND';
              el.scrollIntoView({block: 'center'});
              el.click();
              return 'OK';
            })()
        """.trimIndent()

        return evaluate(script).mapCatching { result ->
            if (result == "NOT_FOUND") throw IllegalStateException("没有编号为 #$index 的元素")
            "已点击 #$index"
        }
    }

    /** 向第 n 个输入框填值。 */
    suspend fun fillElement(index: Int, text: String): Result<String> {
        val escaped = escapeJs(text)
        val script = """
            (function() {
              var sel = 'input,textarea,select,[contenteditable=true]';
              var nodes = Array.prototype.slice.call(document.querySelectorAll(sel));
              var visible = [];
              for (var i = 0; i < nodes.length; i++) {
                var r = nodes[i].getBoundingClientRect();
                if (r.width < 4 || r.height < 4) continue;
                visible.push(nodes[i]);
              }
              var el = visible[$index - 1];
              if (!el) return 'NOT_FOUND';
              el.focus();
              if (el.isContentEditable) {
                el.innerText = '$escaped';
              } else {
                var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                if (setter && setter.set) setter.set.call(el, '$escaped');
                else el.value = '$escaped';
                el.dispatchEvent(new Event('input', {bubbles: true}));
                el.dispatchEvent(new Event('change', {bubbles: true}));
              }
              return 'OK';
            })()
        """.trimIndent()

        return evaluate(script).mapCatching { result ->
            if (result == "NOT_FOUND") throw IllegalStateException("没有编号为 #$index 的输入框")
            "已填入 #$index"
        }
    }

    suspend fun currentUrl(): String = active?.url.orEmpty()

    /** 把查询词拼成当前搜索引擎的地址，供 browser_open 在输入不是 URL 时使用。 */
    fun searchUrl(query: String): String = preferences().searchEngine.searchUrl(query)

    suspend fun title(): Result<String> = evaluate("document.title")

    fun close() {
        mainHandler.post {
            tabs.forEach { tab ->
                (tab.view.parent as? ViewGroup)?.removeView(tab.view)
                runCatching { tab.view.destroy() }
            }
            tabs.clear()
            active = null
            publish()
        }
    }

    private fun unquoteJsString(raw: String?): String {
        if (raw == null || raw == "null") return ""
        // evaluateJavascript 返回的是 JSON 编码的字符串
        return runCatching {
            Json.parseToJsonElement(raw).jsonPrimitive.contentOrNull ?: raw
        }.getOrElse { raw }
    }

    private fun escapeJs(text: String): String = text
        .replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\n", "\\n")
        .replace("\r", "")
}

/**
 * 浏览器面板要显示的状态。
 *
 * hasPage 为 false 时面板显示空态：模型没调用过浏览器，用户也没输过网址。
 */
data class BrowserPage(
    val url: String = "",
    val title: String = "",
    val loading: Boolean = false,
    val hasPage: Boolean = false,
    val canGoBack: Boolean = false,
    val tabs: List<BrowserTabInfo> = emptyList(),
    val activeTabId: String = "",
)

/** 标签页列表里的一行。 */
data class BrowserTabInfo(
    val id: String,
    val title: String,
    val url: String,
)

/** 页面上一个可交互元素。 */
data class ElementRef(
    val index: Int,
    val tag: String,
    val type: String,
    val label: String,
    val x: Int,
    val y: Int,
)
