package ovh.verbois.shokzfiller.ui

import android.widget.Toast
import ovh.verbois.shokzfiller.R
import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.search.SignInStep
import ovh.verbois.shokzfiller.search.signInStep

private const val MUSIC = "https://music.youtube.com"

/** Google's own sign-in page; the application only keeps the resulting YouTube cookies. */
class SignInActivity : ComponentActivity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = runCatching { WebView(this) }.getOrElse {
            Toast.makeText(this, R.string.the_operation_failed, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        web.fitsSystemWindows = true
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        // Google refuses sign-in from a browser announcing itself as embedded.
        web.settings.userAgentString =
            WebSettings.getDefaultUserAgent(this).replace("; wv", "").replace(Regex(" Version/\\S+"), "")
        var done = false
        web.webViewClient =
            object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (done) return
                    val cookies = CookieManager.getInstance().getCookie(MUSIC)
                    when (signInStep(url, cookies)) {
                        SignInStep.Done -> {
                            done = true
                            (application as ShokzApp).signIn(cookies!!)
                            finish()
                        }
                        SignInStep.OpenMusic -> view.loadUrl(MUSIC)
                        SignInStep.Wait -> Unit
                    }
                }
            }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (web.canGoBack()) web.goBack() else finish()
                }
            })
        setContentView(web)
        web.loadUrl(
            "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F")
    }
}
