package com.prsocial.bot

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.round

class MainActivity : AppCompatActivity() {

    companion object {
        // Must match keygen.py & tg_keygen_bot.py
        const val MASTER_SECRET = "YEAXMI_PR_BOT_2026_SUPER_SECRET_KEY_#9988"

        val BG_MAIN = Color.parseColor("#0B0E14")
        val BG_CARD = Color.parseColor("#151B28")
        val BG_INPUT = Color.parseColor("#1E2638")
        val FG_TEXT = Color.parseColor("#F1F5F9")
        val FG_MUTED = Color.parseColor("#94A3B8")
        val ACCENT_GREEN = Color.parseColor("#10B981")
        val ACCENT_GOLD = Color.parseColor("#F59E0B")
        val ACCENT_BLUE = Color.parseColor("#3B82F6")
        val ACCENT_RED = Color.parseColor("#EF4444")
        val BORDER_COLOR = Color.parseColor("#263147")
    }

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("pr_social_prefs", Context.MODE_PRIVATE) }

    // Bot Runtime State
    private var isRunning = false
    private var isPaused = false
    private var completedTasks = 0
    private var targetTasks = 50
    private var doFollow = true
    private var doLike = true

    // Engine Step Machine
    // 0: PR_IDLE_CHECK, 1: PR_WAIT_LINK, 2: IG_WAIT_LOAD, 3: IG_CLICKED_WAIT, 4: PR_SUBMIT_WAIT
    private var engineState = 0
    private var stateTicks = 0
    private var standbyLogShown = false
    private var lastUrlOpened = ""

    // UI References
    private lateinit var rootContainer: FrameLayout
    private lateinit var prWebView: WebView
    private lateinit var igWebView: WebView
    private lateinit var statusBadge: TextView
    private lateinit var countBadge: TextView
    private lateinit var logTextView: TextView
    private lateinit var logScrollView: ScrollView
    private lateinit var btnStart: Button
    private lateinit var btnPause: Button
    private lateinit var btnStop: Button
    private lateinit var targetInput: EditText

    private val desktopUA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = BG_MAIN

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(BG_MAIN)
        }
        setContentView(rootContainer)

        val (valid, daysLeft, msg) = checkSavedLicense()
        if (valid) {
            showDashboardUI(daysLeft)
        } else {
            showActivationUI(msg)
        }
    }

    // ==================== CRYPTO LICENSE SYSTEM ====================
    @SuppressLint("HardwareIds")
    private fun getDeviceId(): String {
        val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_ID"
        val raw = "$androidId-${Build.BRAND}-${Build.MODEL}-${Build.DEVICE}"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        val hex = bytes.joinToString("") { "%02X".format(it) }.substring(0, 12)
        return "${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}"
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02X".format(it) }.substring(0, 16)
    }

    private fun verifyLicenseKey(licenseKey: String, deviceId: String): Triple<Boolean, Double, String> {
        return try {
            val parts = licenseKey.trim().uppercase().split("-")
            if (parts.size != 2) return Triple(false, 0.0, "Invalid license key format.")

            val expiryTimestamp = parts[0].toLong(16)
            val providedSig = parts[1]
            val expectedSig = sha256Short("$deviceId|$expiryTimestamp|$MASTER_SECRET")

            if (providedSig != expectedSig) {
                return Triple(false, 0.0, "License key does not match this Device ID.")
            }

            val now = System.currentTimeMillis() / 1000L
            if (now > expiryTimestamp) {
                return Triple(false, 0.0, "Your subscription has expired. Please renew.")
            }

            val daysLeft = max(1.0, round(((expiryTimestamp - now) / 86400.0) * 10) / 10.0)
            Triple(true, daysLeft, "Active")
        } catch (e: Exception) {
            Triple(false, 0.0, "Corrupted license key.")
        }
    }

    private fun saveSecureLicense(key: String, deviceId: String) {
        val now = System.currentTimeMillis() / 1000L
        val sig = sha256Short("$key|$deviceId|$now|$MASTER_SECRET")
        prefs.edit()
            .putString("lic_key", key)
            .putLong("lic_time", now)
            .putString("lic_sig", sig)
            .apply()
    }

    private fun checkSavedLicense(): Triple<Boolean, Double, String> {
        val deviceId = getDeviceId()
        val savedKey = prefs.getString("lic_key", "") ?: ""
        if (savedKey.isEmpty()) return Triple(false, 0.0, "No active license found on this device.")

        val lastSeen = prefs.getLong("lic_time", 0L)
        val savedSig = prefs.getString("lic_sig", "") ?: ""
        val expectedSig = sha256Short("$savedKey|$deviceId|$lastSeen|$MASTER_SECRET")

        if (savedSig != expectedSig) {
            return Triple(false, 0.0, "License integrity failed. Re-activate.")
        }

        val now = System.currentTimeMillis() / 1000L
        if (now < (lastSeen - 600)) {
            return Triple(false, 0.0, "Device clock tampering detected.")
        }

        val res = verifyLicenseKey(savedKey, deviceId)
        if (res.first && now > lastSeen) {
            saveSecureLicense(savedKey, deviceId)
        }
        return res
    }

    // ==================== ACTIVATION SCREEN ====================
    private fun showActivationUI(statusMsg: String) {
        rootContainer.removeAllViews()
        val deviceId = getDeviceId()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardBg(BG_CARD, BORDER_COLOR, 24f)
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "PR.SOCIAL MOBILE ACTIVATION"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ACCENT_GOLD)
        }
        card.addView(title)

        val errTxt = TextView(this).apply {
            text = statusMsg
            textSize = 12f
            setTextColor(ACCENT_RED)
            setPadding(0, 8, 0, 28)
        }
        card.addView(errTxt)

        val idLabel = TextView(this).apply {
            text = "YOUR HARDWARE DEVICE ID"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(FG_MUTED)
        }
        card.addView(idLabel)

        val idRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 8, 0, 24)
        }

        val idBox = TextView(this).apply {
            text = deviceId
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setTextColor(FG_TEXT)
            background = makeCardBg(BG_INPUT, BORDER_COLOR, 12f)
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        idRow.addView(idBox)

        val copyBtn = Button(this).apply {
            text = "Copy"
            setTextColor(Color.WHITE)
            background = makeCardBg(ACCENT_BLUE, ACCENT_BLUE, 12f)
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Device ID", deviceId))
                Toast.makeText(this@MainActivity, "Device ID Copied!", Toast.LENGTH_SHORT).show()
            }
        }
        idRow.addView(copyBtn)
        card.addView(idRow)

        val keyLabel = TextView(this).apply {
            text = "ENTER LICENSE KEY"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(FG_MUTED)
        }
        card.addView(keyLabel)

        val keyInput = EditText(this).apply {
            hint = "XXXXXXXX-XXXXXXXXXXXXXXXX"
            setHintTextColor(FG_MUTED)
            setTextColor(ACCENT_GOLD)
            typeface = Typeface.MONOSPACE
            background = makeCardBg(BG_INPUT, BORDER_COLOR, 12f)
            setPadding(24, 22, 24, 22)
        }
        card.addView(keyInput)

        val actBtn = Button(this).apply {
            text = "ACTIVATE & LAUNCH BOT"
            setTextColor(Color.parseColor("#052E16"))
            typeface = Typeface.DEFAULT_BOLD
            background = makeCardBg(ACCENT_GREEN, ACCENT_GREEN, 14f)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = 32
            layoutParams = lp
            setOnClickListener {
                val k = keyInput.text.toString().trim()
                val (ok, days, msg) = verifyLicenseKey(k, deviceId)
                if (ok) {
                    saveSecureLicense(k, deviceId)
                    Toast.makeText(this@MainActivity, "Activated ($days days left)!", Toast.LENGTH_SHORT).show()
                    showDashboardUI(days)
                } else {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Activation Failed")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
        card.addView(actBtn)

        val wrapper = FrameLayout(this).apply {
            setPadding(36, 36, 36, 36)
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            addView(card, lp)
        }
        rootContainer.addView(wrapper)
    }

    // ==================== MAIN DASHBOARD & DUAL WEBVIEW ====================
    @SuppressLint("SetJavaScriptEnabled")
    private fun showDashboardUI(daysLeft: Double) {
        rootContainer.removeAllViews()

        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // 1. TOP HEADER BAR
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(BG_CARD)
            setPadding(28, 22, 28, 22)
            gravity = Gravity.CENTER_VERTICAL
        }

        val brandTxt = TextView(this).apply {
            text = "PR.SOCIAL BOT  •  ${daysLeft}d"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(FG_TEXT)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(brandTxt)

        val tgBtn = Button(this).apply {
            text = "TG Alerts"
            textSize = 11f
            setTextColor(ACCENT_GOLD)
            background = makeCardBg(BG_INPUT, BORDER_COLOR, 10f)
            setPadding(20, 8, 20, 8)
            setOnClickListener { openTelegramModal() }
        }
        header.addView(tgBtn)
        mainLayout.addView(header)

        // 2. KPI & CONTROL PANEL
        val ctrlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardBg(BG_CARD, BORDER_COLOR, 16f)
            setPadding(24, 20, 24, 20)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(20, 14, 20, 10)
            layoutParams = lp
        }

        // Status + Completed + Target Row
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        statusBadge = TextView(this).apply {
            text = "Status: Idle"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ACCENT_GOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        statsRow.addView(statusBadge)

        countBadge = TextView(this).apply {
            text = "Done: 0 / 50"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(ACCENT_GREEN)
            setPadding(0, 0, 16, 0)
        }
        statsRow.addView(countBadge)

        targetInput = EditText(this).apply {
            setText(prefs.getInt("target_tasks", 50).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 12f
            setTextColor(FG_TEXT)
            gravity = Gravity.CENTER
            background = makeCardBg(BG_INPUT, BORDER_COLOR, 8f)
            setPadding(18, 8, 18, 8)
        }
        statsRow.addView(targetInput)
        ctrlCard.addView(statsRow)

        // Checkboxes (Follow / Like) + Action Buttons Row
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 16, 0, 0)
        }

        val chkFollow = CheckBox(this).apply {
            text = "Follow"
            isChecked = true
            setTextColor(FG_TEXT)
            textSize = 12f
            setOnCheckedChangeListener { _, checked -> doFollow = checked }
        }
        btnRow.addView(chkFollow)

        val chkLike = CheckBox(this).apply {
            text = "Like"
            isChecked = true
            setTextColor(FG_TEXT)
            textSize = 12f
            setPadding(0, 0, 14, 0)
            setOnCheckedChangeListener { _, checked -> doLike = checked }
        }
        btnRow.addView(chkLike)

        btnStart = Button(this).apply {
            text = "▶ Start"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#052E16"))
            background = makeCardBg(ACCENT_GREEN, ACCENT_GREEN, 10f)
            layoutParams = LinearLayout.LayoutParams(0, 95, 1f)
            setOnClickListener { startBot() }
        }
        btnRow.addView(btnStart)

        btnPause = Button(this).apply {
            text = "⏸ Pause"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = makeCardBg(BG_INPUT, BORDER_COLOR, 10f)
            isEnabled = false
            val lp = LinearLayout.LayoutParams(0, 95, 1f)
            lp.leftMargin = 10
            layoutParams = lp
            setOnClickListener { togglePause() }
        }
        btnRow.addView(btnPause)

        btnStop = Button(this).apply {
            text = "⏹ Stop"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = makeCardBg(BG_INPUT, BORDER_COLOR, 10f)
            isEnabled = false
            val lp = LinearLayout.LayoutParams(0, 95, 1f)
            lp.leftMargin = 10
            layoutParams = lp
            setOnClickListener { stopBot() }
        }
        btnRow.addView(btnStop)
        ctrlCard.addView(btnRow)
        mainLayout.addView(ctrlCard)

        // 3. TAB SWITCHER (PR.SOCIAL | INSTAGRAM | CONSOLE LOGS)
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(20, 4, 20, 8)
        }

        val tabPrBtn = Button(this).apply { text = "1. PR.SOCIAL" }
        val tabIgBtn = Button(this).apply { text = "2. Instagram" }
        val tabLogBtn = Button(this).apply { text = "3. Live Logs" }

        listOf(tabPrBtn, tabIgBtn, tabLogBtn).forEachIndexed { idx, b ->
            b.textSize = 11f
            b.typeface = Typeface.DEFAULT_BOLD
            b.setTextColor(if (idx == 0) ACCENT_GREEN else FG_MUTED)
            b.background = makeCardBg(BG_CARD, BORDER_COLOR, 10f)
            val lp = LinearLayout.LayoutParams(0, 88, 1f)
            if (idx > 0) lp.leftMargin = 8
            b.layoutParams = lp
            tabRow.addView(b)
        }
        mainLayout.addView(tabRow)

        // 4. WORKSPACE STACK (PR WebView, IG WebView, Console Box)
        val workspaceFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setPadding(20, 0, 20, 16)
        }

        prWebView = createConfiguredWebView()
        igWebView = createConfiguredWebView()
        igWebView.visibility = View.GONE

        logScrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#080A0F"))
            setPadding(20, 20, 20, 20)
            visibility = View.GONE
        }
        logTextView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            text = "[READY] Log in to PR.SOCIAL & Instagram tabs first, then press Start.\n"
        }
        logScrollView.addView(logTextView)

        workspaceFrame.addView(prWebView)
        workspaceFrame.addView(igWebView)
        workspaceFrame.addView(logScrollView)
        mainLayout.addView(workspaceFrame)

        fun switchTab(activeIdx: Int) {
            prWebView.visibility = if (activeIdx == 0) View.VISIBLE else View.GONE
            igWebView.visibility = if (activeIdx == 1) View.VISIBLE else View.GONE
            logScrollView.visibility = if (activeIdx == 2) View.VISIBLE else View.GONE

            tabPrBtn.setTextColor(if (activeIdx == 0) ACCENT_GREEN else FG_MUTED)
            tabIgBtn.setTextColor(if (activeIdx == 1) ACCENT_GREEN else FG_MUTED)
            tabLogBtn.setTextColor(if (activeIdx == 2) ACCENT_GREEN else FG_MUTED)
        }

        tabPrBtn.setOnClickListener { switchTab(0) }
        tabIgBtn.setOnClickListener { switchTab(1) }
        tabLogBtn.setOnClickListener { switchTab(2) }

        rootContainer.addView(mainLayout)

        // Load PR.SOCIAL & Instagram
        prWebView.loadUrl("https://pr.social/tasks")
        igWebView.loadUrl("https://www.instagram.com/")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(): WebView {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)

        return WebView(this).apply {
            cm.setAcceptThirdPartyCookies(this, true)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.userAgentString = desktopUA
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                }
            }
            webChromeClient = WebChromeClient()
        }
    }

    // ==================== AUTOMATION LOOP ENGINE ====================
    private fun startBot() {
        if (isRunning) return
        if (!doFollow && !doLike) {
            Toast.makeText(this, "Select Follow or Like first!", Toast.LENGTH_SHORT).show()
            return
        }

        targetTasks = targetInput.text.toString().toIntOrNull() ?: 50
        prefs.edit().putInt("target_tasks", targetTasks).apply()

        isRunning = true
        isPaused = false
        completedTasks = 0
        engineState = 0
        stateTicks = 0
        standbyLogShown = false

        updateUIState()
        appendLog("Automation started! Target: $targetTasks tasks.")
        handler.post(botTickRunnable)
    }

    private fun togglePause() {
        if (!isRunning) return
        isPaused = !isPaused
        updateUIState()
        appendLog(if (isPaused) "Bot Paused." else "Bot Resumed.")
    }

    private fun stopBot() {
        isRunning = false
        isPaused = false
        handler.removeCallbacks(botTickRunnable)
        updateUIState()
        statusBadge.text = "Status: Stopped"
        statusBadge.setTextColor(ACCENT_RED)
        appendLog("Automation stopped.")
    }

    private fun updateUIState() {
        val targetStr = if (targetTasks == 0) "∞" else "$targetTasks"
        countBadge.text = "Done: $completedTasks / $targetStr"

        if (isRunning) {
            btnStart.isEnabled = false
            btnPause.isEnabled = true
            btnStop.isEnabled = true
            btnPause.text = if (isPaused) "▶ Resume" else "⏸ Pause"
            btnStop.background = makeCardBg(ACCENT_RED, ACCENT_RED, 10f)
            statusBadge.text = if (isPaused) "Status: Paused" else "Status: Running"
            statusBadge.setTextColor(if (isPaused) ACCENT_GOLD else ACCENT_GREEN)
        } else {
            btnStart.isEnabled = true
            btnPause.isEnabled = false
            btnStop.isEnabled = false
            btnPause.text = "⏸ Pause"
            btnStop.background = makeCardBg(BG_INPUT, BORDER_COLOR, 10f)
        }
    }

    private val botTickRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            if (isPaused) {
                handler.postDelayed(this, 1000)
                return
            }

            if (targetTasks > 0 && completedTasks >= targetTasks) {
                appendLog("Target ($targetTasks) completed!")
                sendTelegramAlert("Target Completed", "Finished $completedTasks/$targetTasks tasks on mobile.")
                stopBot()
                statusBadge.text = "Status: Completed"
                return
            }

            when (engineState) {
                // STEP 0: Check PR.SOCIAL Task Panel, Skip Comment, Click Start & Extract IG Link
                0 -> {
                    val jsPr = """
                        (function() {
                            const url = window.location.href.toLowerCase();
                            if (url.includes('/login') || document.querySelector("input[type='password']")) {
                                return JSON.stringify({status: "LOGIN_NEEDED"});
                            }

                            const bodyTxt = document.body.innerText || "";
                            if (bodyTxt.includes("No tasks on Instagram right now")) {
                                return JSON.stringify({status: "NO_TASKS"});
                            }

                            // Ensure Instagram tab selected
                            const tabs = Array.from(document.querySelectorAll("button, a, div, span"));
                            const igTab = tabs.find(el => (el.innerText || "").trim() === "Instagram");
                            if (igTab && !url.includes("instagram")) {
                                // Click only if tasks not showing
                            }

                            // Check for Try again or All places taken
                            const retryBtn = Array.from(document.querySelectorAll("button, a")).find(b => /try again/i.test(b.innerText || ""));
                            if (retryBtn) { retryBtn.click(); return JSON.stringify({status: "RETRY_CLICKED"}); }

                            if (bodyTxt.includes("All places are taken")) {
                                const nextBtn = Array.from(document.querySelectorAll("button, a")).find(b => /next task/i.test(b.innerText || ""));
                                if (nextBtn) nextBtn.click();
                                return JSON.stringify({status: "ALL_TAKEN"});
                            }

                            // Check if Instagram URL link is already visible
                            const links = Array.from(document.querySelectorAll("a"));
                            const igLink = links.find(a => a.href && a.href.toLowerCase().includes("instagram.com/"));
                            if (igLink) {
                                return JSON.stringify({status: "LINK_READY", url: igLink.href});
                            }

                            // Check Start button & skip Comment tasks
                            const startBtn = Array.from(document.querySelectorAll("button")).find(b => b.offsetParent !== null && (b.innerText || "").trim().startsWith("Start"));
                            if (startBtn) {
                                const txt = startBtn.innerText.trim();
                                if (txt.includes("Start in")) return JSON.stringify({status: "COUNTDOWN"});

                                let panel = startBtn.parentElement;
                                let panelTxt = "";
                                while (panel && panel.parentElement) {
                                    const t = (panel.innerText || "").toLowerCase();
                                    if (t.includes("sort") || t.includes("networks")) break;
                                    panelTxt = t;
                                    panel = panel.parentElement;
                                }

                                const isComment = panelTxt.includes("comment on instagram") || panelTxt.includes("copy the comment");
                                const isFollow = panelTxt.includes("follow on instagram");
                                const isLike = panelTxt.includes("like on instagram");

                                if (isComment || (isFollow && !${doFollow}) || (isLike && !${doLike})) {
                                    const allowed = [];
                                    if (${doFollow}) allowed.push("follow on instagram");
                                    if (${doLike}) allowed.push("like on instagram");
                                    const alt = Array.from(document.querySelectorAll("div, span, a, p")).find(el => {
                                        const lt = (el.innerText || "").trim().toLowerCase();
                                        return allowed.includes(lt);
                                    });
                                    if (alt) {
                                        alt.click();
                                        return JSON.stringify({status: "SKIPPED_TASK"});
                                    }
                                    return JSON.stringify({status: "ONLY_COMMENT"});
                                }

                                startBtn.click();
                                return JSON.stringify({status: "STARTED_TASK"});
                            }

                            const contBtn = Array.from(document.querySelectorAll("button")).find(b => (b.innerText || "").trim() === "Continue");
                            if (contBtn) {
                                contBtn.click();
                                return JSON.stringify({status: "CONTINUED"});
                            }

                            return JSON.stringify({status: "WAITING"});
                        })();
                    """.trimIndent()

                    prWebView.evaluateJavascript(jsPr) { raw ->
                        handlePrResult(raw)
                    }
                    handler.postDelayed(this, 1600)
                }

                // STEP 1: Wait for Instagram Page to Load & Click Follow / Like
                1 -> {
                    stateTicks++
                    if (stateTicks > 25) {
                        appendLog("Instagram page timeout (>40s). Skipping task...")
                        engineState = 3
                        stateTicks = 0
                        handler.postDelayed(this, 1000)
                        return
                    }

                    val jsIg = """
                        (function() {
                            const url = window.location.href.toLowerCase();
                            if (url.includes("/accounts/login") || url === "https://www.instagram.com/" || url === "https://www.instagram.com/#") {
                                return "IG_LOGIN_EXPIRED";
                            }

                            const cont = Array.from(document.querySelectorAll("button, div[role='button']")).find(b => (b.innerText || "").trim() === "Continue");
                            if (cont) { cont.click(); return "CLICKED_CONTINUE"; }

                            const isPost = url.includes("/p/") || url.includes("/reel/") || url.includes("/tv/");
                            if (isPost) {
                                if (document.querySelector("svg[aria-label='Unlike']")) return "ALREADY_DONE";
                                const likeSvg = document.querySelector("svg[aria-label='Like']");
                                if (likeSvg) {
                                    if (!${doLike}) return "DISABLED";
                                    const btn = likeSvg.closest("button, [role='button']") || likeSvg;
                                    btn.click();
                                    return "CLICKED_LIKE";
                                }
                                return "LOADING";
                            } else {
                                const btns = Array.from(document.querySelectorAll("header button, header [role='button'], main button, main [role='button']"));
                                for (const b of btns) {
                                    const t = (b.innerText || "").trim();
                                    if (/^(Following|Requested)\b/i.test(t)) return "ALREADY_DONE";
                                    if (/^(Follow|Follow Back)$/i.test(t)) {
                                        if (!${doFollow}) return "DISABLED";
                                        b.click();
                                        return "CLICKED_FOLLOW";
                                    }
                                }
                                return "LOADING";
                            }
                        })();
                    """.trimIndent()

                    igWebView.evaluateJavascript(jsIg) { raw ->
                        val res = raw?.replace("\"", "") ?: "LOADING"
                        when (res) {
                            "IG_LOGIN_EXPIRED" -> {
                                appendLog("ERROR: Instagram session expired! Open Tab 2 to login.")
                                sendTelegramAlert("Instagram Expired", "Instagram session logged out on mobile.")
                                stopBot()
                            }
                            "ALREADY_DONE" -> {
                                appendLog("Already Followed/Liked! Submitting on PR.SOCIAL...")
                                engineState = 2
                                stateTicks = 0
                            }
                            "CLICKED_FOLLOW", "CLICKED_LIKE" -> {
                                appendLog("$res! Waiting 1.2s & returning to submit...")
                                engineState = 2
                                stateTicks = 0
                            }
                            "DISABLED" -> {
                                engineState = 3
                                stateTicks = 0
                            }
                        }
                    }
                    handler.postDelayed(this, 1500)
                }

                // STEP 2: Click "Check my follow/like" & "Next task" on PR.SOCIAL
                2 -> {
                    val jsSubmit = """
                        (function() {
                            const checkBtn = Array.from(document.querySelectorAll("button, a, [role='button']")).find(b => /check my|confirm/i.test(b.innerText || ""));
                            if (checkBtn) {
                                checkBtn.click();
                                return "CHECK_CLICKED";
                            }
                            const nextBtn = Array.from(document.querySelectorAll("button, a")).find(b => /next task/i.test(b.innerText || ""));
                            if (nextBtn) {
                                nextBtn.click();
                                return "NEXT_CLICKED";
                            }
                            return "DONE";
                        })();
                    """.trimIndent()

                    prWebView.evaluateJavascript(jsSubmit) { raw ->
                        val res = raw?.replace("\"", "") ?: "DONE"
                        if (res == "CHECK_CLICKED") {
                            appendLog("Verified task (Check my follow/like)...")
                            handler.postDelayed({
                                prWebView.evaluateJavascript(
                                    "Array.from(document.querySelectorAll('button, a')).find(b => /next task/i.test(b.innerText || ''))?.click();",
                                    null
                                )
                            }, 2200)
                        }
                        completedTasks++
                        updateUIState()
                        engineState = 0
                        stateTicks = 0
                    }
                    handler.postDelayed(this, 3200)
                }

                // STEP 3: Skip Failed Task
                3 -> {
                    prWebView.evaluateJavascript(
                        "Array.from(document.querySelectorAll('button, a')).find(b => /cancel task|skip|next task/i.test(b.innerText || ''))?.click();",
                        null
                    )
                    engineState = 0
                    stateTicks = 0
                    handler.postDelayed(this, 1800)
                }
            }
        }
    }

    private fun handlePrResult(raw: String?) {
        try {
            val unescaped = JSONObject("{\"v\":$raw}").getString("v")
            val obj = JSONObject(unescaped)
            when (obj.optString("status")) {
                "LOGIN_NEEDED" -> {
                    appendLog("PR.SOCIAL login required! Please log in on Tab 1.")
                    sendTelegramAlert("PR.SOCIAL Login Required", "Session expired on mobile app.")
                    stopBot()
                }
                "NO_TASKS", "ONLY_COMMENT" -> {
                    if (!standbyLogShown) {
                        appendLog("Standby: No Follow/Like tasks right now. Auto-refreshing every 4s...")
                        statusBadge.text = "Status: Standby"
                        standbyLogShown = true
                    }
                    handler.postDelayed({
                        if (isRunning && !isPaused) prWebView.reload()
                    }, 3500)
                }
                "SKIPPED_TASK" -> {
                    standbyLogShown = false
                    appendLog("Skipped Comment/unselected task...")
                }
                "STARTED_TASK" -> {
                    standbyLogShown = false
                    statusBadge.text = "Status: Running"
                    appendLog("Starting Task #${completedTasks + 1}...")
                }
                "LINK_READY" -> {
                    standbyLogShown = false
                    val targetUrl = obj.optString("url")
                    if (targetUrl.isNotEmpty() && targetUrl != lastUrlOpened) {
                        lastUrlOpened = targetUrl
                        appendLog("Opening Instagram target...")
                        igWebView.loadUrl(targetUrl)
                        engineState = 1
                        stateTicks = 0
                    } else if (targetUrl == lastUrlOpened) {
                        igWebView.loadUrl(targetUrl)
                        engineState = 1
                        stateTicks = 0
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    // ==================== TELEGRAM ALERTS MODAL ====================
    private fun openTelegramModal() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val tokenInput = EditText(this).apply {
            hint = "Telegram Bot Token"
            setText(prefs.getString("tg_token", ""))
        }
        val chatInput = EditText(this).apply {
            hint = "Your Telegram Chat ID"
            setText(prefs.getString("tg_chat", ""))
        }
        layout.addView(tokenInput)
        layout.addView(chatInput)

        AlertDialog.Builder(this)
            .setTitle("Telegram Error Alerts")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit()
                    .putString("tg_token", tokenInput.text.toString().trim())
                    .putString("tg_chat", chatInput.text.toString().trim())
                    .apply()
                appendLog("Telegram alert settings saved.")
                sendTelegramAlert("Connected", "PR.SOCIAL Mobile Bot Telegram alerts are active!")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sendTelegramAlert(title: String, detail: String) {
        val token = prefs.getString("tg_token", "") ?: ""
        val chatId = prefs.getString("tg_chat", "") ?: ""
        if (token.isEmpty() || chatId.isEmpty()) return

        thread {
            try {
                val text = "🚨 <b>PR.SOCIAL Mobile Bot</b>\n<b>Event:</b> $title\n<b>Details:</b> $detail"
                val url = URL("https://api.telegram.org/bot$token/sendMessage")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                val postData = "chat_id=${URLEncoder.encode(chatId, "UTF-8")}&parse_mode=HTML&text=${URLEncoder.encode(text, "UTF-8")}"
                conn.outputStream.use { it.write(postData.toByteArray()) }
                conn.responseCode
            } catch (_: Exception) {
            }
        }
    }

    private fun appendLog(msg: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        logTextView.append("[$time] $msg\n")
        logScrollView.post { logScrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun makeCardBg(fillColor: Int, strokeColor: Int, radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            setStroke(2, strokeColor)
            cornerRadius = radius
        }
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
