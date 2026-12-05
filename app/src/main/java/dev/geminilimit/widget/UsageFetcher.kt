package dev.geminilimit.widget

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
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
    object NeedsLogin : FetchResult()
    data class Failed(val message: String) : FetchResult()
}

/**
 * Loads a provider's usage page in an off-screen WebView that shares cookies with
 * LoginActivity, then runs that provider's script (see Scripts.kt) until it returns numbers.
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

    suspend fun fetch(ctx: Context, provider: Provider): FetchResult = withContext(Dispatchers.Main) {
        withTimeoutOrNull(45_000) { load(ctx.applicationContext, provider) }
            ?: FetchResult.Failed("Isteklo vreme")
    }

    private suspend fun load(ctx: Context, provider: Provider): FetchResult =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            val webView = WebView(ctx)
            configure(webView, ctx)
            // Give the page a real size so client-side rendering lays out normally.
            webView.measure(1080, 2400)
            webView.layout(0, 0, 1080, 2400)

            var finished = false
            var started = false
            var polls = 0
            var lastJson: JSONObject? = null

            fun finish(result: FetchResult) {
                if (finished) return
                finished = true
                handler.removeCallbacksAndMessages(null)
                webView.stopLoading()
                webView.destroy()
                if (cont.isActive) cont.resume(result)
            }

            fun poll() {
                if (finished) return
                webView.evaluateJavascript(provider.extractJs) { raw ->
                    val json = parse(raw)
                    if (json != null) lastJson = json
                    when {
                        json == null -> Unit
                        json.optBoolean("signin") -> return@evaluateJavascript finish(FetchResult.NeedsLogin)
                        json.has("error") ->
                            return@evaluateJavascript finish(FetchResult.Failed(json.getString("error")))
                        json.has("five") && json.has("week") ->
                            return@evaluateJavascript finish(FetchResult.Ok(toUsage(json)))
                    }
                    polls++
                    if (polls >= MAX_POLLS) {
                        val partial = lastJson
                        finish(
                            if (partial != null && (partial.has("five") || partial.has("week")))
                                FetchResult.Ok(toUsage(partial))
                            else FetchResult.Failed("Procenti nisu pronađeni")
                        )
                    } else {
                        handler.postDelayed({ poll() }, POLL_MS)
                    }
                }
            }

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (provider.isLoginUrl(url)) {
                        finish(FetchResult.NeedsLogin)
                    } else if (!started) {
                        started = true
                        handler.postDelayed({ poll() }, POLL_MS)
                    }
                }
            }

            cont.invokeOnCancellation { handler.post { finish(FetchResult.Failed("Otkazano")) } }
            webView.loadUrl(provider.usageUrl)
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

    /** "2026-12-05T17:40:00Z" → "17:40" today, or "čet 09:00" later in the week. */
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
}
