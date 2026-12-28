package com.example.calcplus

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*

class MainActivity : Activity() {
    private lateinit var vault: Vault
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var browser: LinearLayout
    private lateinit var calc: CalculatorView
    private var cancel: CancellationSignal? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        vault = Vault(this)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) =
                r.url.scheme !in listOf("http", "https")
            override fun doUpdateVisitedHistory(v: WebView, url: String, reload: Boolean) {
                if (!address.hasFocus()) address.setText(url)
            }
        }
        address = EditText(this).apply {
            hint = "Search or enter address"
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> load(text.toString()); true }
        }
        val bar = LinearLayout(this)
        fun button(label: String, action: (View) -> Unit) = Button(this).apply {
            text = label
            setOnClickListener(action)
            bar.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        button("‹") { web.goBack() }
        button("›") { web.goForward() }
        button("↻") { web.reload() }
        button("Lock") { lock() }
        button("⋮") { menu(it) }

        browser = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(address)
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar)
        }
        calc = CalculatorView(this, vault, ::unlock, ::fingerprint)
        setContentView(FrameLayout(this).apply { addView(browser); addView(calc) })
        load("https://duckduckgo.com")
        lock()
    }

    private fun load(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            "." in t && " " !in t -> "https://$t"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(t)
        }
        hideKeyboard()
        address.clearFocus()
        web.loadUrl(url)
    }

    private fun hideKeyboard() = getSystemService(InputMethodManager::class.java)
        .hideSoftInputFromWindow(window.decorView.windowToken, 0)

    private fun menu(anchor: View) = PopupMenu(this, anchor).apply {
        menu.add(0, 1, 0, "Fingerprint unlock").apply { isCheckable = true; isChecked = vault.fingerprint }
        menu.add(0, 2, 1, "Share page")
        menu.add(0, 3, 2, "Change passcode")
        setOnMenuItemClickListener {
            if (it.itemId == 3) {
                hideKeyboard()
                calc.startChange()
                calc.visibility = View.VISIBLE
                browser.visibility = View.GONE
            } else if (it.itemId == 2) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, web.url)
                startActivity(Intent.createChooser(send, null))
            } else if (vault.fingerprint) {
                vault.disableFingerprint()
                toast("Fingerprint unlock off")
            } else {
                toast(if (vault.enableFingerprint()) "On. Hold = to use it"
                      else "Add a fingerprint in Android settings first")
            }
            true
        }
        show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun lock() {
        cancel?.cancel()
        hideKeyboard()
        address.clearFocus()
        calc.reset()
        calc.visibility = View.VISIBLE
        browser.visibility = View.GONE
        web.onPause()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun unlock() {
        calc.visibility = View.GONE
        browser.visibility = View.VISIBLE
        web.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun fingerprint() {
        if (!vault.fingerprint) return
        val cipher = vault.cipher() ?: return
        val signal = CancellationSignal()
        cancel = signal
        BiometricPrompt.Builder(this).setTitle("Continue")
            .setNegativeButton("Cancel", mainExecutor) { _, _ -> }
            .build()
            .authenticate(BiometricPrompt.CryptoObject(cipher), signal, mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                        try { r.cryptoObject.cipher?.doFinal(ByteArray(1)) ?: return } catch (e: Exception) { return }
                        unlock()
                    }
                })
    }

    override fun onStop() {
        super.onStop()
        CookieManager.getInstance().flush()
        lock()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (browser.visibility == View.VISIBLE && web.canGoBack()) web.goBack()
        else @Suppress("DEPRECATION") super.onBackPressed()
    }
}
