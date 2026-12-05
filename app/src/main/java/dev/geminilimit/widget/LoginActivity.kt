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

/**
 * Sign in once inside this WebView (Google for Gemini, claude.ai for Claude). Cookies stay in
 * the app's own WebView storage on the phone and only go to those sites, as in a browser.
 */
class LoginActivity : Activity() {

    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val provider = Provider.fromKey(intent.getStringExtra(EXTRA_PROVIDER))
        title = provider.label

        web = WebView(this)
        UsageFetcher.configure(web, this)
        web.webViewClient = WebViewClient()

        val done = Button(this).apply {
            text = getString(R.string.login_done)
            setOnClickListener {
                CookieManager.getInstance().flush()
                UsageStore.setEnabled(this@LoginActivity, provider, true)
                UsageWorker.schedule(this@LoginActivity)
                UsageWorker.refreshNow(this@LoginActivity)
                finish()
            }
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(done)
        })
        web.loadUrl(provider.loginUrl)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_PROVIDER = "provider"

        fun intent(ctx: Context, p: Provider) =
            Intent(ctx, LoginActivity::class.java).putExtra(EXTRA_PROVIDER, p.key)
    }
}
