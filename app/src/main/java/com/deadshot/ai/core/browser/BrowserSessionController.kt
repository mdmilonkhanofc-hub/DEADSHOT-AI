package com.deadshot.ai.core.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.domain.ActionRiskPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.json.JSONTokener
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class BrowserActionStatus { IDLE, RUNNING, NEEDS_APPROVAL, SUCCEEDED, FAILED, BLOCKED, CANCELLED }

data class BrowserPendingAction(
    val id: String,
    val description: String,
    val payloadHash: String
)

data class BrowserUiState(
    val address: String = "",
    val title: String = "DEADSHOT Browser",
    val loading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val pageText: String = "",
    val actionStatus: BrowserActionStatus = BrowserActionStatus.IDLE,
    val statusMessage: String = "Enter an HTTPS address to open a page.",
    val pendingAction: BrowserPendingAction? = null
)

/**
 * Sandboxed WebView session. Remote page content is treated as untrusted data.
 * There is no JavaScript bridge, file/content access, mixed content, or
 * automatic form submission. Financial DOM actions require a separate approval.
 */
class BrowserSessionController(context: Context? = null) : BrowserSessionReader {
    private val appContext = context?.applicationContext
    private val pinnedResourceLoader = PinnedHttpsBrowserResourceLoader()
    private val mutableState = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = mutableState.asStateFlow()
    @Volatile private var webView: WebView? = null
    @Volatile private var pendingPayload: PendingPayload? = null
    @Volatile private var pendingPageRead: CompletableDeferred<String>? = null
    private val navigationMutex = Mutex()

    init {
        // Android exposes one ServiceWorkerController for the process. Install
        // the pinned client during AppContainer construction, before any Browser
        // WebView is created or any persisted service worker becomes active.
        ServiceWorkerController.getInstance().apply {
            serviceWorkerWebSettings.allowContentAccess = false
            serviceWorkerWebSettings.allowFileAccess = false
            setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse =
                    pinnedResourceLoader.intercept(request)
            })
        }
    }

    private data class PendingPayload(
        val action: BrowserAction,
        val digest: String
    )

    private sealed class BrowserAction {
        data class Tap(val label: String) : BrowserAction()
        data class Fill(val label: String, val value: String) : BrowserAction()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun attach(view: WebView) {
        webView = view
        // All HTTP(S) loads are served by the DNS-pinned, read-only transport.
        // Service-worker fetches must use the same transport rather than bypassing
        // WebViewClient interception. Cookies are not forwarded to remote pages.
        CookieManager.getInstance().setAcceptCookie(false)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { _, _, _, _, _ ->
            updateStatus(BrowserActionStatus.BLOCKED, "Downloads are disabled in this browser session. Use a separate, owner-reviewed file import flow.")
        }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            safeBrowsingEnabled = true
            mediaPlaybackRequiresUserGesture = true
            userAgentString = userAgentString + " DEADSHOTBrowser/1.0"
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(webView: WebView?, newProgress: Int) {
                mutableState.value = mutableState.value.copy(progress = newProgress)
            }

            override fun onReceivedTitle(webView: WebView?, title: String?) {
                mutableState.value = mutableState.value.copy(title = title?.take(180).orEmpty().ifBlank { "Web page" })
            }
        }
        view.webViewClient = object : WebViewClient() {
            /**
             * Every HTTP(S) main-frame and subresource request is fulfilled by the
             * DNS-pinned transport. Never return null for a network request: that
             * would let Chromium resolve the hostname outside the validated pin.
             */
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse =
                request?.let(pinnedResourceLoader::intercept)
                    ?: WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        403,
                        "Blocked by DEADSHOT network policy",
                        mapOf("Cache-Control" to "no-store"),
                        "Invalid browser request.".byteInputStream()
                    )

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                return !isAllowedHttpsUrl(url)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                pendingPayload = null
                mutableState.value = mutableState.value.copy(
                    pendingAction = null,
                    address = url.orEmpty(),
                    loading = true,
                    progress = 0,
                    pageText = "",
                    actionStatus = BrowserActionStatus.RUNNING,
                    statusMessage = "Loading page…"
                )
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val current = view ?: return
                mutableState.value = mutableState.value.copy(
                    address = url.orEmpty(),
                    loading = false,
                    progress = 100,
                    canGoBack = current.canGoBack(),
                    canGoForward = current.canGoForward(),
                    actionStatus = BrowserActionStatus.IDLE,
                    statusMessage = "Page loaded. Page content is untrusted and cannot grant permissions."
                )
                inspectVisibleText { text ->
                    pendingPageRead?.let { waiter ->
                        if (!waiter.isCompleted) waiter.complete(
                            "URL: " + url.orEmpty() + "\nTITLE: " + mutableState.value.title +
                                "\nVISIBLE_TEXT:\n" + text
                        )
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    pendingPageRead?.let { waiter ->
                        if (!waiter.isCompleted) waiter.completeExceptionally(
                            IllegalStateException(error?.description?.toString() ?: "Page load failed.")
                        )
                    }
                    mutableState.value = mutableState.value.copy(
                        loading = false,
                        actionStatus = BrowserActionStatus.FAILED,
                        statusMessage = error?.description?.toString()?.take(240)
                            ?: "The page could not be loaded."
                    )
                }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: android.net.http.SslError?) {
                handler?.cancel()
                pendingPageRead?.let { waiter ->
                    if (!waiter.isCompleted) waiter.completeExceptionally(
                        SecurityException("TLS certificate validation failed.")
                    )
                }
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    actionStatus = BrowserActionStatus.BLOCKED,
                    statusMessage = "TLS certificate validation failed. Navigation was blocked."
                )
            }
        }
        mutableState.value = mutableState.value.copy(
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward()
        )
    }

    /** Destroy the WebView only when the owning activity is disposed. */
    fun detach(view: WebView, destroy: Boolean = false) {
        pendingPayload = null
        pendingPageRead?.let { waiter ->
            if (!waiter.isCompleted) waiter.cancel(
                kotlinx.coroutines.CancellationException("Browser owner was disposed.")
            )
        }
        pendingPageRead = null
        if (destroy) {
            if (webView === view) webView = null
            mutableState.value = mutableState.value.copy(
                loading = false,
                pendingAction = null,
                actionStatus = BrowserActionStatus.IDLE
            )
            runCatching { view.stopLoading() }
            runCatching { view.webChromeClient = null }
            runCatching { view.webViewClient = WebViewClient() }
            runCatching { view.destroy() }
        }
    }

    /** Opens a checked HTTPS page and returns visible text as untrusted data. */
    override suspend fun openAndInspect(rawAddress: String): String = navigationMutex.withLock {
        val normalized = normalizeAddress(rawAddress)
            ?: throw IllegalArgumentException("Only valid HTTPS URLs are permitted.")
        val lease = withContext(Dispatchers.Main.immediate) {
            webView?.let { it to false } ?: run {
                val context = appContext
                    ?: throw IllegalStateException("Background browser context is unavailable.")
                val created = WebView(context)
                attach(created)
                created to true
            }
        }
        val view = lease.first
        val waiter = CompletableDeferred<String>()
        pendingPageRead?.let { previous ->
            if (!previous.isCompleted) previous.cancel()
        }
        pendingPageRead = waiter
        try {
            withContext(Dispatchers.Main.immediate) {
                pendingPayload = null
                mutableState.value = mutableState.value.copy(
                    pendingAction = null,
                    loading = true,
                    actionStatus = BrowserActionStatus.RUNNING,
                    statusMessage = "Opening HTTPS page for owner-requested read-only inspection…"
                )
                view.loadUrl(normalized)
            }
            withTimeout(30_000L) { waiter.await() }
        } finally {
            if (pendingPageRead === waiter) pendingPageRead = null
            if (lease.second) {
                withContext(Dispatchers.Main.immediate) {
                    if (webView === view) detach(view, destroy = true)
                }
            }
        }
    }

    fun navigate(rawAddress: String) {
        val normalized = normalizeAddress(rawAddress)
            ?: return updateStatus(BrowserActionStatus.BLOCKED, "Enter a valid HTTPS URL. HTTP, file and content URLs are blocked.")
        val view = webView
            ?: return updateStatus(BrowserActionStatus.FAILED, "Browser view is not attached.")
        pendingPayload = null
        pendingPageRead?.let { waiter ->
            if (!waiter.isCompleted) waiter.cancel(
                kotlinx.coroutines.CancellationException("Manual navigation superseded the scheduled page inspection.")
            )
        }
        pendingPageRead = null
        mutableState.value = mutableState.value.copy(
            pendingAction = null,
            actionStatus = BrowserActionStatus.RUNNING,
            statusMessage = "Opening the requested HTTPS page…"
        )
        view.loadUrl(normalized)
    }

    fun goBack() {
        val view = webView ?: return
        if (view.canGoBack()) view.goBack()
    }

    fun goForward() {
        val view = webView ?: return
        if (view.canGoForward()) view.goForward()
    }

    fun reload() {
        webView?.reload()
    }

    fun stop() {
        webView?.stopLoading()
        pendingPageRead?.let { waiter ->
            if (!waiter.isCompleted) waiter.cancel(
                kotlinx.coroutines.CancellationException("Owner stopped page loading.")
            )
        }
        pendingPageRead = null
        mutableState.value = mutableState.value.copy(
            loading = false,
            actionStatus = BrowserActionStatus.IDLE,
            statusMessage = "Page loading stopped."
        )
    }

    fun inspectVisibleText(onComplete: ((String) -> Unit)? = null) {
        val script = """
            (function() {
              const text = document.body ? document.body.innerText : '';
              return text.slice(0, 12000);
            })();
        """.trimIndent()
        evaluate(script) { result ->
            val parsed = decodeJavascriptString(result).orEmpty()
            mutableState.value = mutableState.value.copy(
                pageText = parsed.take(MAX_PAGE_TEXT_CHARS),
                statusMessage = if (parsed.isBlank()) {
                    "No visible text was exposed by this page. Canvas, protected or embedded content may not be readable."
                } else {
                    "Visible page text inspected locally. It remains untrusted data."
                }
            )
            onComplete?.invoke(parsed.take(MAX_PAGE_TEXT_CHARS))
        }
    }

    /** Inspect the currently loaded page without navigating or taking any action. */
    override suspend fun inspectCurrentPage(): String {
        val view = webView ?: throw IllegalStateException("Browser is not initialized.")
        require(mutableState.value.address.startsWith("https://", ignoreCase = true)) {
            "No HTTPS page is currently loaded."
        }
        val waiter = CompletableDeferred<String>()
        withContext(Dispatchers.Main.immediate) {
            if (webView !== view) throw IllegalStateException("Browser session changed.")
            inspectVisibleText { text ->
                waiter.complete(
                    "URL: " + mutableState.value.address +
                        "\nTITLE: " + mutableState.value.title +
                        "\nVISIBLE_TEXT:\n" + text
                )
            }
        }
        return withTimeout(10_000L) { waiter.await() }
    }

    fun requestTapExactText(label: String) {
        val normalized = label.trim()
        if (normalized.isBlank() || normalized.length > MAX_LABEL_CHARS) {
            updateStatus(BrowserActionStatus.FAILED, "Enter one exact visible button or link label.")
            return
        }
        requestAction(BrowserAction.Tap(normalized), "Tap page control: $normalized")
    }

    fun requestFillExactField(label: String, value: String) {
        val normalizedLabel = label.trim()
        if (normalizedLabel.isBlank() || normalizedLabel.length > MAX_LABEL_CHARS ||
            value.length > MAX_FIELD_VALUE_CHARS
        ) {
            updateStatus(BrowserActionStatus.FAILED, "Field label or value is outside the supported length.")
            return
        }
        if (SENSITIVE_FIELD_LABEL.containsMatchIn(normalizedLabel)) {
            updateStatus(BrowserActionStatus.BLOCKED, "Password, PIN, OTP, card and authentication fields are excluded from browser automation.")
            return
        }
        requestAction(BrowserAction.Fill(normalizedLabel, value), "Fill page field: $normalizedLabel")
    }

    fun scrollPage(down: Boolean) {
        evaluate(if (down) "window.scrollBy({top: Math.max(240, window.innerHeight * 0.72), behavior: 'smooth'});" else "window.scrollBy({top: -Math.max(240, window.innerHeight * 0.72), behavior: 'smooth'});") {
            mutableState.value = mutableState.value.copy(
                actionStatus = BrowserActionStatus.SUCCEEDED,
                statusMessage = "Scroll command sent to the current page. The resulting content is not independently verified."
            )
        }
    }

    fun approvePendingAction() {
        val payload = pendingPayload ?: return
        val displayed = mutableState.value.pendingAction ?: return
        if (displayed.payloadHash != payload.digest) {
            pendingPayload = null
            updateStatus(BrowserActionStatus.BLOCKED, "Displayed approval does not match the pending browser action.")
            return
        }
        inspectPageContext { context ->
            val currentDigest = context?.let { digest(payload.action, it) }
            if (context == null || currentDigest != payload.digest) {
                pendingPayload = null
                mutableState.value = mutableState.value.copy(
                    pendingAction = null,
                    actionStatus = BrowserActionStatus.BLOCKED,
                    statusMessage = "The page changed or could not be inspected after approval. No action was performed; review and approve the new page state."
                )
                return@inspectPageContext
            }
            pendingPayload = null
            mutableState.value = mutableState.value.copy(
                pendingAction = null,
                actionStatus = BrowserActionStatus.RUNNING,
                statusMessage = "Page and action snapshot match. Executing the exact owner-approved browser action…"
            )
            execute(payload.action, ownerApproved = true, pageContext = context)
        }
    }

    fun rejectPendingAction() {
        pendingPayload = null
        mutableState.value = mutableState.value.copy(
            pendingAction = null,
            actionStatus = BrowserActionStatus.CANCELLED,
            statusMessage = "Browser action rejected. No page control was activated."
        )
    }

    private fun requestAction(action: BrowserAction, description: String) {
        inspectPageContext { pageContext ->
            if (pageContext == null) {
                updateStatus(
                    BrowserActionStatus.BLOCKED,
                    "The current page could not be inspected. Browser actions fail closed until visible page context is available."
                )
                return@inspectPageContext
            }
            val financial = isFinancialAction(action, pageContext)
            if (financial) {
                val hash = digest(action, pageContext)
                pendingPayload = PendingPayload(action, hash)
                mutableState.value = mutableState.value.copy(
                    pendingAction = BrowserPendingAction(
                        id = hash.take(16),
                        description = description,
                        payloadHash = hash
                    ),
                    actionStatus = BrowserActionStatus.NEEDS_APPROVAL,
                    statusMessage = "The current page and requested action appear payment-related. Approval is bound to this page snapshot."
                )
                return@inspectPageContext
            }
            execute(action, ownerApproved = false, pageContext = pageContext)
        }
    }

    private fun execute(action: BrowserAction, ownerApproved: Boolean, pageContext: String) {
        // Re-read the page immediately before dispatch. This closes the gap
        // between the initial risk scan/owner approval and the actual DOM event.
        inspectPageContext { latestContext ->
            if (latestContext == null || digest(action, latestContext) != digest(action, pageContext)) {
                pendingPayload = null
                mutableState.value = mutableState.value.copy(
                    pendingAction = null,
                    actionStatus = BrowserActionStatus.BLOCKED,
                    statusMessage = "The page changed between inspection and dispatch. No control was activated; inspect and request the action again."
                )
                return@inspectPageContext
            }
            executeOnVerifiedPage(action, ownerApproved, latestContext)
        }
    }

    private fun executeOnVerifiedPage(action: BrowserAction, ownerApproved: Boolean, pageContext: String) {
        val financial = isFinancialAction(action, pageContext)
        if (financial && !ownerApproved) {
            requestAction(action, "Payment-related page action")
            return
        }
        when (action) {
            is BrowserAction.Tap -> {
                val script = """
                    (function(target) {
                      const visible = el => !!(el && el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden');
                      const candidates = Array.from(document.querySelectorAll('button,a,[role="button"],input[type="button"],input[type="submit"]'))
                        .filter(el => visible(el) && [el.innerText, el.value, el.getAttribute('aria-label')].some(v => (v || '').trim() === target));
                      if (candidates.length !== 1) return JSON.stringify({ok:false, reason:candidates.length === 0 ? 'No exact visible button or link was found.' : 'More than one visible control has that label.'});
                      const el = candidates[0];
                      if (el.disabled || el.getAttribute('aria-disabled') === 'true') return JSON.stringify({ok:false, reason:'The exact matching control is disabled.'});
                      el.click();
                      return JSON.stringify({ok:true, reason:'The exact visible control received a click event. Resulting page state must be inspected separately.'});
                    })(__TARGET__);
                """.trimIndent().replace("__TARGET__", JSONObject.quote((action as BrowserAction.Tap).label))
                evaluate(script) { result -> reportActionResult(result) }
            }
            is BrowserAction.Fill -> {
                val script = """
                    (function(label, value) {
                      const visible = el => !!(el && el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden');
                      const controls = Array.from(document.querySelectorAll('input:not([type]):not([disabled]),input[type="text"],input[type="search"],input[type="email"],input[type="tel"],input[type="url"],input[type="number"],textarea'))
                        .filter(el => visible(el) && !el.disabled && !el.readOnly);
                      const matches = controls.filter(el => {
                        const id = el.id || '';
                        const labelText = Array.from(document.querySelectorAll('label'))
                          .filter(l => l.htmlFor === id && id).map(l => l.innerText || '').join(' ');
                        const aria = el.getAttribute('aria-label') || el.getAttribute('placeholder') || '';
                        return [labelText, aria].some(v => v.trim() === label);
                      });
                      if (matches.length !== 1) return JSON.stringify({ok:false, reason:matches.length === 0 ? 'No exact editable field was found.' : 'More than one editable field has that label.'});
                      const el = matches[0];
                      if (el.autocomplete && /cc-|one-time-code|current-password|new-password/i.test(el.autocomplete)) return JSON.stringify({ok:false, reason:'Sensitive authentication or payment fields are excluded.'});
                      const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')?.set;
                      if (setter) setter.call(el, value); else el.value = value;
                      el.dispatchEvent(new Event('input', {bubbles:true}));
                      el.dispatchEvent(new Event('change', {bubbles:true}));
                      return JSON.stringify({ok:true, reason:'Text was entered into one exact visible field. The form was not submitted.'});
                    })(__LABEL__, __VALUE__);
                """.trimIndent()
                    .replace("__LABEL__", JSONObject.quote((action as BrowserAction.Fill).label))
                    .replace("__VALUE__", JSONObject.quote(action.value))
                evaluate(script) { result -> reportActionResult(result) }
            }
        }
    }

    private fun reportActionResult(raw: String?) {
        val payload = decodeJavascriptString(raw).orEmpty()
        val json = runCatching { JSONObject(payload) }.getOrNull()
        val accepted = json?.optBoolean("ok", false) == true
        val reason = json?.optString("reason").orEmpty().ifBlank { "The page did not return an action receipt." }
        mutableState.value = mutableState.value.copy(
            actionStatus = if (accepted) BrowserActionStatus.SUCCEEDED else BrowserActionStatus.FAILED,
            statusMessage = reason
        )
        if (accepted) inspectVisibleText()
    }

    private fun isFinancialAction(action: BrowserAction, pageContext: String): Boolean {
        val actionText = when (action) {
            is BrowserAction.Tap -> action.label
            is BrowserAction.Fill -> action.label + "\\n" + action.value
        }
        val combined = actionText + "\\n" + pageContext.take(MAX_PAGE_TEXT_CHARS)
        return ActionRiskPolicy.isFinancialOperation(ActionKind.NAVIGATE_UI, combined) ||
            ActionRiskPolicy.isFinancialOperation(ActionKind.EDIT_LOCAL_DRAFT, combined)
    }

    private fun inspectPageContext(callback: (String?) -> Unit) {
        val script = """
            (function() {
              var links = Array.from(document.querySelectorAll('a[href]'))
                .map(function(anchor) {
                  return {
                    url: anchor.href || '',
                    text: (anchor.innerText || anchor.textContent || '').trim().slice(0, 160)
                  };
                })
                .filter(function(link) {
                  return link.url.indexOf('https://') === 0 && link.text.length > 0;
                })
                .slice(0, 12);
              return JSON.stringify({
                url: location.href || '',
                title: document.title || '',
                text: document.body ? document.body.innerText.slice(0, 8000) : '',
                links: links
              });
            })();
        """.trimIndent()
        evaluate(script) { raw ->
            val decoded = decodeJavascriptString(raw)
            val json = decoded?.let { runCatching { JSONObject(it) }.getOrNull() }
            val url = json?.optString("url").orEmpty()
            val title = json?.optString("title").orEmpty()
            val pageText = json?.optString("text").orEmpty().take(MAX_PAGE_TEXT_CHARS)
            val sourceLinks = json?.optJSONArray("links")?.let { links ->
                buildList {
                    for (index in 0 until links.length()) {
                        val link = links.optJSONObject(index) ?: continue
                        val linkUrl = link.optString("url")
                        val label = link.optString("text").take(160)
                        if (label.isNotBlank() && isAllowedHttpsUrl(linkUrl)) {
                            add("$label — $linkUrl")
                        }
                    }
                }
            }.orEmpty()
            if (json == null || !isAllowedHttpsUrl(url) || (title.isBlank() && pageText.isBlank())) {
                callback(null)
            } else {
                callback(buildString {
                    append(url).append("\\n").append(title).append("\\n").append(pageText)
                    if (sourceLinks.isNotEmpty()) {
                        append("\\n\\nSOURCE LINKS (unverified search/page links):\\n")
                        sourceLinks.forEach { append("- ").append(it).append('\\n') }
                    }
                })
            }
        }
    }

    private fun evaluate(script: String, callback: (String?) -> Unit) {
        val view = webView
        if (view == null) {
            updateStatus(BrowserActionStatus.FAILED, "Browser view is not attached.")
            return
        }
        view.evaluateJavascript(script) { callback(it) }
    }

    private fun decodeJavascriptString(value: String?): String? {
        if (value.isNullOrBlank() || value == "null") return null
        return runCatching {
            JSONTokener(value).nextValue() as? String
        }.getOrNull()
    }

    private fun updateStatus(status: BrowserActionStatus, message: String) {
        mutableState.value = mutableState.value.copy(actionStatus = status, statusMessage = message)
    }

    private fun normalizeAddress(raw: String): String? =
        BrowserUrlPolicy.normalizeAddress(raw)

    private fun isAllowedHttpsUrl(raw: String): Boolean =
        BrowserUrlPolicy.isAllowedHttpsUrl(raw)

    private fun digest(action: BrowserAction, pageContext: String): String {
        val material = when (action) {
            is BrowserAction.Tap -> "tap\\n" + action.label
            is BrowserAction.Fill -> "fill\\n" + action.label + "\\n" + action.value
        } + "\\nPAGE\\n" + pageContext
        return MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_URL_CHARS = 2_048
        const val MAX_LABEL_CHARS = 120
        const val MAX_FIELD_VALUE_CHARS = 2_000
        const val MAX_PAGE_TEXT_CHARS = 12_000
        val SENSITIVE_FIELD_LABEL = Regex(
            """(?i)(password|passcode|pin|otp|one.time.code|cvv|cvc|card number|account number|security code|পাসওয়ার্ড|পাসওয়ার্ড|পিন|ওটিপি|কার্ড নম্বর)"""
        )
    }
}
