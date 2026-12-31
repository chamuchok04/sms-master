package `in`.acmpro.smsmaster

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Telephony
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.screens.AppearanceScreen
import `in`.acmpro.smsmaster.screens.ComposeScreen
import `in`.acmpro.smsmaster.screens.InboxScreen
import `in`.acmpro.smsmaster.screens.MoneyScreen
import `in`.acmpro.smsmaster.screens.RemindersScreen
import `in`.acmpro.smsmaster.screens.SettingsScreen
import `in`.acmpro.smsmaster.screens.SetupScreen
import `in`.acmpro.smsmaster.screens.ThreadScreen
import `in`.acmpro.smsmaster.ui.Palette
import `in`.acmpro.smsmaster.ui.Splash
import `in`.acmpro.smsmaster.ui.Ui

/** One screen in the app. Views are built in code. */
abstract class Screen(val a: MainActivity) {
    val ui: Ui get() = a.ui
    val p: Palette get() = a.ui.p
    private var root: View? = null
    abstract fun build(): View
    open fun onShow() {}
    open fun onHide() {}
    open fun onBack(): Boolean = false
    /** The app went to the background (or the phone locked). */
    open fun onBackground() {}
    open val usesKeyboard: Boolean = false
    fun view(): View = root ?: build().also { root = it }
}

private var reopen: String? = null

class MainActivity : Activity() {
    lateinit var ui: Ui
    private lateinit var root: LinearLayout
    private lateinit var host: FrameLayout
    private lateinit var nav: LinearLayout
    private var lockCover: View? = null
    private var splash: Splash? = null

    private val stack = ArrayList<Screen>()
    private val tabs = arrayOfNulls<Screen>(4)
    var tab = 0
        private set
    private var current: Screen? = null

    private val results = HashMap<Int, (Int, Intent?) -> Unit>()
    private val permCallbacks = HashMap<Int, (Map<String, Boolean>) -> Unit>()
    private var nextReq = 100

    private var navInset = 0
    private var imeInset = 0
    private var unlocked = false
    private var leftAt = 0L
    private var backCallback: Any? = null
    private var backRegistered = false

    private val onChange: () -> Unit = { refreshSoon() }
    private val refreshTask = Runnable { current?.onShow() }

    val prefs by lazy { Prefs(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        build()
        // Cold start from the launcher: show the opening screen while the inbox loads behind it.
        if (savedInstanceState == null && prefs.setupDone && (intent?.action == null || intent?.action == Intent.ACTION_MAIN))
            splash = Splash(this, ui).also { it.show(window.decorView as ViewGroup) }
        Changes.listen(onChange)
        if (!prefs.setupDone) setRoot(SetupScreen(this)) else showTab(0)
        // Coming back from an Appearance change (which rebuilds the screen): reopen where the user was.
        if (prefs.setupDone && savedInstanceState != null && reopen == "appearance") { showTab(3); push(AppearanceScreen(this)) }
        reopen = null
        handleIntent(intent)
    }

    /** The inbox has its first rows: let the opening screen go. */
    fun inboxReady() { splash?.ready(); splash = null }

    override fun onDestroy() {
        Changes.unlisten(onChange)
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (prefs.theme == "system" && Palette.isDark(this) != ui.p.dark) recreate()
    }

    private fun build() {
        ui = Ui(this, Palette.of(this))
        val p = ui.p
        window.decorView.background = p.background()
        lightBars(!p.dark)
        if (prefs.appLock || prefs.screenProtect) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)

        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = p.background() }
        host = FrameLayout(this)
        root.addView(host, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        nav = buildNav()
        root.addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        root.setOnApplyWindowInsetsListener { v, insets -> applyInsets(insets); insets }
    }

    @Suppress("DEPRECATION")
    private fun applyInsets(insets: WindowInsets) {
        val top: Int; val bottom: Int; val left: Int; val right: Int; val ime: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            top = sys.top; bottom = sys.bottom; left = sys.left; right = sys.right
            ime = insets.getInsets(WindowInsets.Type.ime()).bottom
        } else {
            top = insets.systemWindowInsetTop; left = insets.systemWindowInsetLeft; right = insets.systemWindowInsetRight
            val b = insets.systemWindowInsetBottom
            val stable = insets.stableInsetBottom
            if (b > stable + ui.dp(80)) { ime = b; bottom = stable } else { ime = 0; bottom = b }
        }
        navInset = bottom; imeInset = ime
        root.setPadding(left, top, right, 0)
        layoutBottom()
    }

    private fun layoutBottom() {
        val showNav = stack.isEmpty() && current != null && current !is SetupScreen && imeInset == 0
        nav.visibility = if (showNav) View.VISIBLE else View.GONE
        nav.setPadding(0, ui.dp(6), 0, navInset + ui.dp(6))
        host.setPadding(0, 0, 0, if (showNav) 0 else maxOf(navInset, imeInset))
    }

    private fun lightBars(light: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val f = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) f else 0, f)
        } else @Suppress("DEPRECATION") {
            var flags = window.decorView.systemUiVisibility
            flags = if (light) flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            if (Build.VERSION.SDK_INT >= 27) flags = if (light) flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            window.decorView.systemUiVisibility = flags
        }
    }

    // ---------- bottom tabs ----------
    private val tabDefs = listOf(
        Triple("Inbox", R.drawable.ic_nav_inbox, 0), Triple("Finance", R.drawable.ic_nav_money, 1),
        Triple("Reminders", R.drawable.ic_bell, 2), Triple("Settings", R.drawable.ic_settings, 3)
    )
    private val navItems = ArrayList<LinearLayout>()

    private fun buildNav(): LinearLayout {
        val p = ui.p
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(p.surface); elevation = ui.dpf(8) }
        navItems.clear()
        for ((label, icon, i) in tabDefs) {
            val item = ui.col(4).apply {
                gravity = Gravity.CENTER
                minimumHeight = ui.dp(56)
                isClickable = true; isFocusable = true
                background = ui.ripple(null, 16)
                contentDescription = label
                setOnClickListener { showTab(i) }
            }
            val pillBox = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(ui.dp(56), ui.dp(30)).apply { gravity = Gravity.CENTER_HORIZONTAL } }
            pillBox.addView(ui.icon(icon, p.muted, 22).apply { layoutParams = FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER) })
            item.addView(pillBox)
            item.addView(ui.text(label, 12, 700, p.muted).apply { gravity = Gravity.CENTER })
            bar.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            navItems.add(item)
        }
        return bar
    }

    private fun paintNav() {
        val p = ui.p
        for ((i, item) in navItems.withIndex()) {
            val on = i == tab
            val box = item.getChildAt(0) as FrameLayout
            box.background = if (on) ui.rounded(p.accentSoft, 15) else null
            (box.getChildAt(0) as android.widget.ImageView).setColorFilter(if (on) p.accent else p.muted)
            (item.getChildAt(1) as TextView).setTextColor(if (on) p.accent else p.muted)
            item.isSelected = on
        }
    }

    fun showTab(i: Int) {
        for (s in stack) s.onHide()
        stack.clear()
        tab = i
        val s = tabs[i] ?: when (i) {
            0 -> InboxScreen(this)
            1 -> MoneyScreen(this)
            2 -> RemindersScreen(this)
            else -> SettingsScreen(this)
        }.also { tabs[i] = it }
        display(s)
        paintNav()
    }

    fun push(s: Screen) { stack.add(s); display(s) }

    fun pop() {
        if (stack.isEmpty()) return
        stack.removeAt(stack.size - 1).onHide()
        display(stack.lastOrNull() ?: tabs[tab] ?: InboxScreen(this).also { tabs[tab] = it })
    }

    /** Replace everything with one screen (setup). */
    fun setRoot(s: Screen) { for (x in stack) x.onHide(); stack.clear(); stack.add(s); display(s) }

    fun finishSetup() {
        prefs.setupDone = true
        `in`.acmpro.smsmaster.data.Derive.ensure(this)
        for (x in stack) x.onHide()
        stack.clear()
        showTab(0)
    }

    private fun display(s: Screen) {
        current?.let { if (it !== s) it.onHide() }
        hideKeyboard()
        current = s
        host.removeAllViews()
        val v = s.view()
        (v.parent as? ViewGroup)?.removeView(v)
        host.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        layoutBottom()
        s.onShow()
        updateBack()
    }

    private fun refreshSoon() { Bg.cancel(refreshTask); Bg.uiDelayed(250, refreshTask) }

    // ---------- back ----------
    private fun handleBack(): Boolean {
        val s = current
        if (s != null && s.onBack()) return true
        if (stack.isNotEmpty() && !(stack.size == 1 && stack[0] is SetupScreen)) { pop(); return true }
        if (stack.isEmpty() && tab != 0) { showTab(0); return true }
        return false
    }

    private fun wantsBack(): Boolean = (stack.isNotEmpty() && !(stack.size == 1 && stack[0] is SetupScreen)) || (stack.isEmpty() && tab != 0) || current?.let { it is ThreadScreen || it is ComposeScreen } == true

    private fun updateBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val cb = (backCallback as? android.window.OnBackInvokedCallback) ?: android.window.OnBackInvokedCallback {
            if (!handleBack()) { unregisterBack(); onBackFallthrough() }
        }.also { backCallback = it }
        val want = wantsBack()
        if (want && !backRegistered) { onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb); backRegistered = true }
        else if (!want) unregisterBack()
    }

    private fun unregisterBack() {
        if (Build.VERSION.SDK_INT < 33 || !backRegistered) return
        (backCallback as? android.window.OnBackInvokedCallback)?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        backRegistered = false
    }

    private fun onBackFallthrough() { moveTaskToBack(true) }

    @Deprecated("Below Android 13 only")
    override fun onBackPressed() {
        if (!handleBack()) @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------- intents ----------
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        splash?.dismiss(); splash = null
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i == null || !prefs.setupDone) return
        when (i.action) {
            "open.money" -> showTab(1)
            "open.plans", "open.reminders" -> showTab(2)
            "open.thread" -> {
                val t = i.getLongExtra("thread", -1)
                if (t > 0) { showTab(0); push(ThreadScreen(this, t)) }
            }
            Intent.ACTION_SENDTO, Intent.ACTION_SEND, Intent.ACTION_VIEW -> {
                val data = i.data
                val body = i.getStringExtra("sms_body") ?: i.getStringExtra(Intent.EXTRA_TEXT) ?: data?.getQueryParameterSafe("body")
                val to = data?.schemeSpecificPart?.substringBefore('?')?.let { Uri.decode(it) }?.trim()
                showTab(0)
                if (!to.isNullOrBlank()) {
                    val first = to.split(',', ';').first().trim()
                    val thread = try { SmsStore(this).threadIdFor(setOf(first)) } catch (_: Exception) { -1L }
                    if (thread > 0) push(ThreadScreen(this, thread, draft = body, addressHint = first))
                    else push(ComposeScreen(this, to = first, body = body))
                } else push(ComposeScreen(this, body = body))
                i.action = null
            }
        }
    }

    private fun Uri.getQueryParameterSafe(k: String): String? = try {
        if (isOpaque) Uri.parse("x://h?" + (schemeSpecificPart.substringAfter('?', ""))).getQueryParameter(k) else getQueryParameter(k)
    } catch (_: Exception) { null }

    // ---------- results & permissions ----------
    fun launch(intent: Intent, cb: (Int, Intent?) -> Unit) {
        val req = nextReq++
        results[req] = cb
        try { @Suppress("DEPRECATION") startActivityForResult(intent, req) }
        catch (e: Exception) { results.remove(req); toast("No app on this phone can do that.") }
    }

    @Deprecated("Framework API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        results.remove(requestCode)?.invoke(resultCode, data)
    }

    fun askPermissions(perms: List<String>, cb: (Map<String, Boolean>) -> Unit) {
        val need = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) { cb(perms.associateWith { true }); return }
        val req = nextReq++
        permCallbacks[req] = cb
        requestPermissions(need.toTypedArray(), req)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val m = HashMap<String, Boolean>()
        for ((i, s) in permissions.withIndex()) m[s] = grantResults.getOrNull(i) == PackageManager.PERMISSION_GRANTED
        permCallbacks.remove(requestCode)?.invoke(m)
    }

    fun isDefaultSms(): Boolean = Telephony.Sms.getDefaultSmsPackage(this) == packageName

    /** Asks Android to make SMS Master the default SMS app. */
    fun requestDefault(cb: (Boolean) -> Unit) {
        if (isDefaultSms()) { cb(true); return }
        val i = if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_SMS)) { toast("This phone doesn't allow changing the SMS app."); cb(false); return }
            rm.createRequestRoleIntent(RoleManager.ROLE_SMS)
        } else Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
        launch(i) { _, _ -> cb(isDefaultSms()) }
    }

    // ---------- app lock ----------
    override fun onStart() {
        super.onStart()
        if (leftAt > 0 && System.currentTimeMillis() - leftAt > 30_000) unlocked = false
        if (prefs.appLock && !unlocked) lock()
        if (prefs.setupDone) current?.onShow()
    }

    override fun onStop() {
        super.onStop(); leftAt = System.currentTimeMillis()
        current?.onBackground()
        for (t in tabs) if (t !== current) t?.onBackground()
    }

    private fun lock() {
        if (lockCover == null) {
            val p = ui.p
            val c = ui.col(14).apply {
                gravity = Gravity.CENTER
                setBackgroundColor(p.bg)
                isClickable = true
                addView(ui.tile(R.drawable.ic_lock, p.accent, 64, 20).apply { (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL })
                addView(ui.text("SMS Master is locked", 20, 800).apply { gravity = Gravity.CENTER })
                addView(ui.primaryButton("Unlock") { authenticate() }.apply { layoutParams = LinearLayout.LayoutParams(ui.dp(200), ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL } })
            }
            (window.decorView as ViewGroup).addView(c, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            lockCover = c
        }
        authenticate()
    }

    private fun unlock() {
        unlocked = true
        lockCover?.let { (it.parent as? ViewGroup)?.removeView(it) }
        lockCover = null
    }

    private fun authenticate() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isDeviceSecure) { unlock(); return }
        val title = "Unlock SMS Master"
        if (Build.VERSION.SDK_INT >= 29) {
            val b = BiometricPrompt.Builder(this).setTitle(title)
            if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
            b.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { unlock() }
            })
        } else {
            @Suppress("DEPRECATION") val i = km.createConfirmDeviceCredentialIntent(title, null)
            if (i == null) unlock() else launch(i) { res, _ -> if (res == RESULT_OK) unlock() }
        }
    }

    /** Rebuilds the screen with the new look. [reopenWhat] brings the user back to that page afterwards. */
    fun applyLookChange(reopenWhat: String? = null) { reopen = reopenWhat; recreate() }

    /** Plays the brand animation again (Settings > Replay splash). */
    fun replaySplash() { Splash(this, ui).also { it.show(window.decorView as ViewGroup); it.ready() } }

    // ---------- small helpers ----------
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    fun dialog(): AlertDialog.Builder = AlertDialog.Builder(this,
        if (ui.p.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)

    fun choose(title: String?, items: List<String>, cb: (Int) -> Unit) {
        dialog().apply { if (title != null) setTitle(title) }.setItems(items.toTypedArray()) { _, w -> cb(w) }.show()
    }

    fun confirm(title: String, message: String, yes: String, cb: () -> Unit) {
        dialog().setTitle(title).setMessage(message).setPositiveButton(yes) { _, _ -> cb() }.setNegativeButton("Cancel", null).show()
    }

    fun info(title: String, message: String) { dialog().setTitle(title).setMessage(message).setPositiveButton("OK", null).show() }

    fun ask(title: String, message: String?, hint: String, secret: Boolean = false, initial: String = "", cb: (String) -> Unit) {
        val e = EditText(this).apply {
            this.hint = hint
            setText(initial)
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
            setTextColor(ui.p.text); setHintTextColor(ui.p.muted)
        }
        val box = FrameLayout(this).apply { setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0); addView(e) }
        dialog().setTitle(title).apply { if (message != null) setMessage(message) }.setView(box)
            .setPositiveButton("OK") { _, _ -> cb(e.text.toString()) }.setNegativeButton("Cancel", null).show()
        e.requestFocus()
    }

    fun hideKeyboard() {
        val v = currentFocus ?: return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0)
    }

    fun showKeyboard(v: View) {
        v.requestFocus()
        v.postDelayed({ getSystemService(InputMethodManager::class.java)?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT) }, 150)
    }

    @Suppress("unused") private val keepColor = Color.TRANSPARENT
}
