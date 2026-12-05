package dev.geminilimit.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Sign in once inside this WebView (Google for Gemini, claude.ai for Claude). Cookies stay in
 * the app's own WebView storage on the phone and only go to those sites, as in a browser.
 *
 * "Pročitaj limite" reads the numbers from this visible, signed-in page, which works even
 * when the background refresh can't.
 */
class LoginActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var provider: Provider
    private val scope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        provider = Provider.fromKey(intent.getStringExtra(EXTRA_PROVIDER))
        title = provider.label

        web = WebView(this)
        UsageFetcher.configure(web, this)
        web.webViewClient = WebViewClient()

        val read = Button(this).apply {
            text = getString(R.string.read_now)
            setOnClickListener { readVisible(this) }
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(read)
        })
        web.loadUrl(provider.loginUrl)
    }

    private fun readVisible(button: Button) {
        CookieManager.getInstance().flush()
        UsageStore.setEnabled(this, provider, true)
        UsageWorker.schedule(this)
        button.isEnabled = false
        button.text = getString(R.string.reading)

        scope.launch {
            // Open the usage page in this same visible WebView, then read it.
            val url = web.url.orEmpty()
            if (!url.startsWith(provider.usageUrl)) {
                UsageFetcher.loadAndWait(web, provider.usageUrl)
                web.webViewClient = WebViewClient()
            }
            val result = UsageFetcher.read(web, provider)
            UsageFetcher.store(this@LoginActivity, provider, result)

            button.isEnabled = true
            button.text = getString(R.string.read_now)
            when (result) {
                is FetchResult.Ok -> {
                    Toast.makeText(
                        this@LoginActivity,
                        getString(R.string.read_ok, provider.label, result.usage.fiveHour, result.usage.weekly),
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
                is FetchResult.NeedsLogin -> toast(getString(R.string.err_login) + " (" + result.why + ")")
                is FetchResult.Failed -> toast(result.message)
            }
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        scope.cancel()
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_PROVIDER = "provider"

        fun intent(ctx: Context, p: Provider) =
            Intent(ctx, LoginActivity::class.java).putExtra(EXTRA_PROVIDER, p.key)
    }
}
