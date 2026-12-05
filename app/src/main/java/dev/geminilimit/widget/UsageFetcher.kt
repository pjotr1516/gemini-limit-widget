package dev.geminilimit.widget

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume

sealed class FetchResult {
    data class Ok(val usage: Usage) : FetchResult()
    data class NeedsLogin(val why: String) : FetchResult()
    data class Failed(val message: String) : FetchResult()
}

/**
 * Reads usage by running a provider's script (Scripts.kt) in a WebView that shares cookies
 * with LoginActivity. fetch() uses an off-screen WebView for background refresh; read() works
 * on any WebView, including the visible one in LoginActivity.
 */
object UsageFetcher {
    private const val POLL_MS = 500L
    private const val MAX_POLLS = 40

    /** Google refuses sign-in from user agents that look like an embedded WebView. */
    fun browserUserAgent(ctx: Context): String =
        WebSettings.getDefaultUserAgent(ctx)
            .replace("; wv", "")
            .replace(Regex("Version/\\d+(\\.\\d+)* "), "")

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView, ctx: Context) {
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = browserUserAgent(ctx)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    }

    /** Background refresh: load the usage page off-screen, then read it. */
    suspend fun fetch(ctx: Context, provider: Provider): FetchResult = withContext(Dispatchers.Main) {
        val webView = WebView(ctx.applicationContext)
        try {
            configure(webView, ctx.applicationContext)
            // Give the page a real size so client-side rendering lays out normally.
            webView.measure(1080, 2400)
            webView.layout(0, 0, 1080, 2400)
            withTimeoutOrNull(50_000) {
                val url = loadAndWait(webView, provider.usageUrl)
                if (provider.isLoginUrl(url)) FetchResult.NeedsLogin("preusmereno na prijavu")
                else read(webView, provider)
            } ?: FetchResult.Failed("Isteklo vreme")
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }

    /** Loads a URL and returns the final URL once the page has finished loading. */
    suspend fun loadAndWait(webView: WebView, url: String): String =
        suspendCancellableCoroutine { cont ->
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, finalUrl: String) {
                    if (cont.isActive) cont.resume(finalUrl)
                }
            }
            webView.loadUrl(url)
        }

    /** Polls the provider's script on an already-loaded page. Must run on the main thread. */
    suspend fun read(webView: WebView, provider: Provider): FetchResult {
        // Let the Claude script start a fresh request even if it already ran on this page.
        evaluate(webView, "window.__cuStarted=false;window.__cu=null;")
        var last: JSONObject? = null
        repeat(MAX_POLLS) {
            delay(POLL_MS)
            val json = parse(evaluate(webView, provider.extractJs)) ?: return@repeat
            last = json
            when {
                json.optBoolean("signin") ->
                    return FetchResult.NeedsLogin(json.optString("why", "nisi prijavljen"))
                json.has("error") -> return FetchResult.Failed(json.getString("error"))
                json.has("five") && json.has("week") -> return FetchResult.Ok(toUsage(json))
            }
        }
        val partial = last
        return when {
            partial != null && (partial.has("five") || partial.has("week")) -> FetchResult.Ok(toUsage(partial))
            else -> FetchResult.Failed(
                "Procenti nisu pronađeni" +
                    (partial?.optString("debug")?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
            )
        }
    }

    private suspend fun evaluate(webView: WebView, js: String): String? =
        suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(js) { if (cont.isActive) cont.resume(it) }
        }

    private fun parse(raw: String?): JSONObject? = try {
        // evaluateJavascript returns the value as a JSON literal, e.g. "\"{...}\"" or null
        if (raw == null || raw == "null") null
        else JSONObject(JSONArray("[$raw]").getString(0))
    } catch (e: Exception) {
        null
    }

    private fun toUsage(j: JSONObject) = Usage(
        fiveHour = if (j.has("five")) j.getInt("five").coerceIn(0, 100) else -1,
        weekly = if (j.has("week")) j.getInt("week").coerceIn(0, 100) else -1,
        fiveHourReset = j.optString("fiveReset").ifBlank { formatReset(j.optString("fiveResetAt")) },
        weeklyReset = j.optString("weekReset").ifBlank { formatReset(j.optString("weekResetAt")) },
        updatedAt = System.currentTimeMillis(),
        manual = false,
        error = "",
    )

    /** "2026-12-05T17:40:00Z" → "↻ 17:40" today, or "↻ čet 09:00" later in the week. */
    fun formatReset(iso: String): String {
        if (iso.isBlank()) return ""
        return try {
            val t = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
            val now = OffsetDateTime.now().atZoneSameInstant(ZoneId.systemDefault())
            val pattern = if (Duration.between(now, t).toHours() < 20) "HH:mm" else "EEE HH:mm"
            "↻ " + t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        } catch (e: Exception) {
            ""
        }
    }

    /** Saves a result and fires alerts; shared by the worker and LoginActivity. */
    fun store(ctx: Context, p: Provider, r: FetchResult) {
        when (r) {
            is FetchResult.Ok -> {
                UsageStore.save(ctx, p, r.usage)
                Alerts.check(ctx, p, r.usage)
            }
            is FetchResult.NeedsLogin ->
                UsageStore.saveError(ctx, p, ctx.getString(R.string.err_login) + " (" + r.why + ")")
            is FetchResult.Failed -> UsageStore.saveError(ctx, p, r.message)
        }
        UsageWidget.refreshAll(ctx)
    }
}
