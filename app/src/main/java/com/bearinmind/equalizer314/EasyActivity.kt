package com.bearinmind.equalizer314

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.bearinmind.equalizer314.audio.DeviceIdentity
import com.bearinmind.equalizer314.audio.EqService
import com.bearinmind.equalizer314.audio.SessionEffectManager
import com.bearinmind.equalizer314.state.EasyModel
import com.bearinmind.equalizer314.state.EasyStore
import com.bearinmind.equalizer314.state.EqPreferencesManager
import com.bearinmind.equalizer314.ui.EasyBandsView
import com.bearinmind.equalizer314.ui.EasyCurveView
import com.bearinmind.equalizer314.ui.EasyIconView
import com.bearinmind.equalizer314.ui.PlainLabels
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar

/**
 * Trblwave's Easy mode: Sound, Devices, Presets and Settings tabs over a dark glass look.
 *
 * Sound lives in [EasyModel] (saved by [EasyStore]): each output device keeps its own preset
 * and volume boost, presets can be shared by many devices, trying a sound never overwrites
 * one, and editing a built-in makes your own copy. The active sound is handed to the engine
 * as Simple mode's 10 gains plus the boost; EqService does the same on its own when the
 * output device changes, so switching works with this screen closed.
 * Advanced mode is the original MainActivity, untouched.
 */
class EasyActivity : AppCompatActivity() {

    private enum class Tab { SOUND, DEVICES, PRESETS, SETTINGS }

    private lateinit var eqPrefs: EqPreferencesManager
    private lateinit var store: EasyStore
    private lateinit var model: EasyModel
    private var service: EqService? = null
    private var tab = Tab.SOUND
    private var undoSnap: EasyModel? = null
    private var welcomeChoiceEasy = true
    private var started = false

    private lateinit var root: FrameLayout
    private lateinit var page: LinearLayout
    private lateinit var title: TextView
    private lateinit var powerBtn: FrameLayout
    private lateinit var powerIcon: EasyIconView
    private lateinit var scroll: ScrollView
    private lateinit var body: LinearLayout
    private lateinit var nav: LinearLayout

    // Sound tab parts updated live while dragging
    private var curveView: EasyCurveView? = null
    private var bandsView: EasyBandsView? = null
    /** Slider group on screen: 0 Bass, 1 Mids, 2 Treble. */
    private var group = 0
    private var soundCheckBox: LinearLayout? = null

    private val handler = Handler(Looper.getMainLooper())
    private var applyQueued = false
    private val applyRunnable = Runnable { applyQueued = false; pushToEngine(sync = false) }

    // ---- colours: the app's dark gray, with glass panels ----
    private val cBg = 0xFF0E0E10.toInt()
    private val cText = 0xFFF2F2F2.toInt()
    private val cSub = 0xFFB4B4B4.toInt()
    private val cMuted = 0xFFA6A6A6.toInt()
    private val cGlass = 0x11FFFFFF
    private val cGlassStroke = 0x1CFFFFFF
    private val cLight = 0xFFEDEDED.toInt()
    private val cOk = 0xFF9BE3B0.toInt()
    private val cWarn = 0xFFFFB4B4.toInt()
    private val cDraft = 0xFFFFD58A.toInt()

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, b: IBinder?) {
            service = (b as? EqService.EqBinder)?.service
            if (tab == Tab.SETTINGS) refreshSoundCheck()
        }
        override fun onServiceDisconnected(name: ComponentName?) { service = null }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                EasyStore.ACTION_EASY_CHANGED -> { model = store.load(); render() }
                EqService.ACTION_EQ_STARTED, EqService.ACTION_EQ_STOPPED -> { updatePower(); if (tab == Tab.SETTINGS) refreshSoundCheck() }
                SessionEffectManager.ACTION_SESSIONS_CHANGED -> if (tab == Tab.SETTINGS) refreshSoundCheck()
            }
        }
    }

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(BackupManager.exportAll(this).toByteArray()) }
            Toast.makeText(this, R.string.backup_and_restore, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.restore_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val text = contentResolver.openInputStream(uri)?.use { BackupManager.readLimited(it) }
            if (text != null && BackupManager.importAll(this, text)) {
                Toast.makeText(this, R.string.backup_restored, Toast.LENGTH_SHORT).show()
                startService(Intent(this, EqService::class.java).setAction(EqService.ACTION_RELOAD_PREFS))
                model = store.load(); commit(); render()
            } else Toast.makeText(this, R.string.not_a_valid_backup, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.restore_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    // ================= lifecycle =================

    override fun onCreate(savedInstanceState: Bundle?) {
        // Easy mode is always the dark-gray look, whatever the phone's theme (its dialogs follow).
        delegate.localNightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        eqPrefs = EqPreferencesManager(this)
        if (!eqPrefs.isEasyMode() && eqPrefs.wasEasyModeAsked()) { openAdvanced(); return }
        started = true
        store = EasyStore(this)
        store.migrateIfNeeded(eqPrefs)
        // Easy mode always plays the 10 sliders (Simple mode's engine path).
        eqPrefs.saveSimpleEqEnabled(true)
        // Advanced mode's "EQ curve off" switch has no control here; left off, the sliders would do nothing.
        if (!eqPrefs.getEqEnabled()) {
            eqPrefs.saveEqEnabled(true)
            if (eqPrefs.getPowerState()) try {
                startService(Intent(this, EqService::class.java).setAction(EqService.ACTION_RELOAD_PREFS))
            } catch (_: Exception) {}
        }
        model = store.load()
        followCurrentDevice()
        commit()
        tab = savedInstanceState?.getString("tab")?.let { runCatching { Tab.valueOf(it) }.getOrNull() } ?: Tab.SOUND

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        root = FrameLayout(this).apply { setBackgroundColor(cBg) }
        root.addView(BlobsView(this), FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        WindowInsetsControllerCompat(window, root).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }

        if (eqPrefs.wasEasyModeAsked()) buildApp() else buildWelcome()

        val filter = IntentFilter().apply {
            addAction(EasyStore.ACTION_EASY_CHANGED)
            addAction(EqService.ACTION_EQ_STARTED)
            addAction(EqService.ACTION_EQ_STOPPED)
            addAction(SessionEffectManager.ACTION_SESSIONS_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(receiver, filter)
        // Flag 0: connect whenever the service runs, never start it just by opening the app.
        bindService(Intent(this, EqService::class.java), conn, 0)
    }

    override fun onResume() {
        super.onResume()
        if (!started || !::page.isInitialized) return
        model = store.load()
        followCurrentDevice()
        render()
        // Earbud battery in the notification needs "Nearby devices": ask once, when a Bluetooth device is in use.
        if (model.currentDevice?.kind == EasyModel.Kind.BLUETOOTH) askBluetoothPermission(fromUser = false)
    }

    private val btPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) sendBroadcast(Intent(EqService.ACTION_NOTIFICATION_REFRESH).setPackage(packageName))
        if (tab == Tab.SETTINGS) refreshSoundCheck()
    }

    /** Asks for BLUETOOTH_CONNECT (Android 12+). Automatic asks happen once; a tap after a refusal opens App info. */
    private fun askBluetoothPermission(fromUser: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (com.bearinmind.equalizer314.audio.BluetoothBatteryTracker.hasPermission(this)) return
        val asked = eqPrefs.wasBluetoothPermissionAsked()
        if (!fromUser && asked) return
        val perm = android.Manifest.permission.BLUETOOTH_CONNECT
        if (fromUser && asked && !shouldShowRequestPermissionRationale(perm)) {
            // Android won't show the dialog again: send them to App info → Permissions.
            try {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", packageName, null)))
                Toast.makeText(this, R.string.battery_permission_settings, Toast.LENGTH_LONG).show()
            } catch (_: Exception) {}
            return
        }
        eqPrefs.setBluetoothPermissionAsked()
        btPermLauncher.launch(perm)
    }

    override fun onPause() {
        // Leaving the screen mid-hold must never leave the EQ off.
        stopCompare()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tab", tab.name)
    }

    override fun onDestroy() {
        if (started) {
            handler.removeCallbacksAndMessages(null)
            try { unregisterReceiver(receiver) } catch (_: Exception) {}
            try { unbindService(conn) } catch (_: Exception) {}
        }
        super.onDestroy()
    }

    private fun openAdvanced() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** Make sure the model knows which output is playing (the service tells us when it runs; else ask Android). */
    private fun followCurrentDevice() {
        var key = EqService.staticLastDeviceKey
        var label = EqService.staticLastDeviceLabel
        if (key == null) {
            val am = getSystemService(AudioManager::class.java)
            val best = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.filter { DeviceIdentity.keyOf(it) != null }
                ?.maxByOrNull { DeviceIdentity.priority(it) }
            if (best != null) { key = DeviceIdentity.keyOf(best); label = DeviceIdentity.labelOf(this, best) }
        }
        if (key != null && (model.currentKey != key || model.device(key) == null)) {
            model.routeTo(key, label ?: "", System.currentTimeMillis())
            store.save(model)
        }
    }

    // ================= engine =================

    /** Save the model and hand the active sound + boost to the engine. */
    private fun commit() {
        store.save(model)
        pushToEngine()
    }

    private fun pushToEngine(sync: Boolean = true) {
        if (store.applyToEngine(model, eqPrefs, sync)) service?.applyEasySound()
    }

    /** While dragging: at most one engine update every 150 ms (each one rewrites the live EQ). */
    private fun queueApply() {
        if (applyQueued) return
        applyQueued = true
        handler.postDelayed(applyRunnable, 150L)
    }

    private fun isPowerOn() = eqPrefs.getPowerState()

    private fun togglePower() {
        if (isPowerOn()) {
            startService(Intent(this, EqService::class.java).setAction(EqService.ACTION_STOP))
            eqPrefs.savePowerState(false)
        } else {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                Toast.makeText(this, R.string.requires_android_9, Toast.LENGTH_LONG).show(); return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 100)
            }
            pushToEngine()
            val i = Intent(this, EqService::class.java).setAction(EqService.ACTION_AUTO_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
            eqPrefs.savePowerState(true)
        }
        updatePower()
        if (tab == Tab.SOUND) render()
    }

    private fun updatePower() {
        if (!::powerBtn.isInitialized) return
        val on = isPowerOn()
        powerBtn.background = round(26, if (on) cLight else cGlass, if (on) cLight else 0x33FFFFFF)
        powerIcon.color = if (on) cBg else 0xFFBDBDBD.toInt()
        powerBtn.contentDescription = getString(R.string.easy_power_desc)
        ViewCompat.setStateDescription(powerBtn, getString(if (on) R.string.on else R.string.off_2))
    }

    // ================= structure =================

    private fun buildApp() {
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(page, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        title = text("", 28f, cText, bold = true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        top.addView(title)
        powerIcon = EasyIconView(this, EasyIconView.POWER, 24)
        powerBtn = FrameLayout(this).apply {
            addView(powerIcon, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { togglePower() }
            asButton(this)
        }
        top.addView(powerBtn, LinearLayout.LayoutParams(dp(52), dp(52)))
        page.addView(top)

        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(140)) }
        scroll.addView(body)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = round(26, 0xD81C1C20.toInt(), cGlassStroke)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            elevation = dp(8).toFloat()
        }
        root.addView(nav, FrameLayout.LayoutParams(-1, dp(76), Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(14)) })

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            page.setPadding(0, bars.top, 0, 0)
            (nav.layoutParams as FrameLayout.LayoutParams).bottomMargin = dp(14) + bars.bottom
            nav.requestLayout()
            body.setPadding(dp(16), dp(4), dp(16), dp(140) + bars.bottom) // tab bar (76 + 14 margin) plus room to breathe
            insets
        }
        render()
    }

    private fun render() {
        if (!::page.isInitialized) return
        title.text = getString(when (tab) {
            Tab.SOUND -> R.string.tab_sound; Tab.DEVICES -> R.string.tab_devices
            Tab.PRESETS -> R.string.tab_presets; Tab.SETTINGS -> R.string.tab_settings
        })
        powerBtn.visibility = if (tab == Tab.SOUND) View.VISIBLE else View.GONE
        updatePower()
        body.removeAllViews()
        curveView = null; bandsView = null; soundCheckBox = null
        when (tab) {
            Tab.SOUND -> buildSound()
            Tab.DEVICES -> buildDevices()
            Tab.PRESETS -> buildPresets()
            Tab.SETTINGS -> buildSettings()
        }
        buildNav()
    }

    private fun buildNav() {
        nav.removeAllViews()
        val items = listOf(
            Triple(Tab.SOUND, R.string.tab_sound, EasyIconView.SOUND),
            Triple(Tab.DEVICES, R.string.tab_devices, EasyIconView.HEADPHONES),
            Triple(Tab.PRESETS, R.string.tab_presets, EasyIconView.LIST),
            Triple(Tab.SETTINGS, R.string.tab_settings, EasyIconView.GEAR),
        )
        for ((t, label, icon) in items) {
            val on = t == tab
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = if (on) round(18, 0x29FFFFFF, 0) else null
                addView(EasyIconView(this@EasyActivity, icon, 24).apply { color = if (on) Color.WHITE else cMuted })
                // Wrap-content + centred: a vertical LinearLayout otherwise stretches the label to full width, left-aligned.
                addView(text(getString(label), 12f, if (on) Color.WHITE else cMuted, bold = true).apply { setPadding(0, dp(3), 0, 0); gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(-2, -2))
                setOnClickListener { if (tab != t) { tab = t; scroll.scrollTo(0, 0); render() } }
                asButton(this)
                if (on) ViewCompat.setStateDescription(this, getString(R.string.on))
            }
            nav.addView(item, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(2); marginEnd = dp(2) })
        }
    }

    // ================= Sound =================

    private fun buildSound() {
        stopCompare() // the page is rebuilt: a press on the old button can't send its release any more
        val dev = model.currentDevice
        val preset = model.activePreset

        // Device card
        val devCard = row(gap = 14).apply { background = round(24, cGlass, cGlassStroke); setPadding(dp(16), dp(14), dp(14), dp(14)) }
        devCard.addView(iconBox(iconFor(dev?.kind)))
        val devText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        devText.addView(text(dev?.name ?: getString(R.string.easy_this_device), 16f, cText, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        devText.addView(text(getString(R.string.easy_now_playing, kindText(dev?.kind)), 13f, cSub).apply { maxLines = 1 })
        devCard.addView(devText, LinearLayout.LayoutParams(0, -2, 1f))
        val presetBtn = row(gap = 6).apply {
            background = round(14, 0x14FFFFFF, 0x2EFFFFFF)
            setPadding(dp(14), 0, dp(10), 0)
            addView(text(if (model.hasDraft) getString(R.string.easy_draft_tag, pname(preset)) else pname(preset), 14f, cText, bold = true)
                .apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = dp(110) })
            addView(EasyIconView(this@EasyActivity, EasyIconView.CHEVRON_DOWN, 16))
            setOnClickListener { showPickSheet(null) }
            asButton(this)
        }
        devCard.addView(presetBtn, LinearLayout.LayoutParams(-2, dp(44)))
        body.addView(devCard)

        val others = model.devicesUsing(preset.id).filter { it.key != model.currentKey }.map { it.name }
        val draft = model.hasDraft
        val note = when {
            draft -> getString(if (preset.builtIn) R.string.easy_draft_note_builtin else R.string.easy_draft_note, pname(preset))
            !model.remember -> getString(R.string.easy_note_shared_all)
            preset.builtIn -> getString(R.string.easy_note_builtin)
            others.isNotEmpty() -> getString(R.string.easy_note_also, pname(preset), others.joinToString(", "))
            else -> getString(R.string.easy_note_own)
        }
        body.addView(text(note, if (draft) 14f else 13f, if (draft) cDraft else cMuted, bold = draft).apply { setPadding(dp(6), dp(8), dp(6), dp(12)) })
        if (!isPowerOn()) body.addView(text(getString(R.string.easy_eq_off), 14f, cWarn).apply { setPadding(dp(6), 0, dp(6), dp(12)) })
        if (EqPreferencesManager.quickNormal) body.addView(text(getString(R.string.quick_normal_note), 14f, cDraft, bold = true).apply {
            setPadding(dp(6), 0, dp(6), dp(12))
            setOnClickListener { sendToService(EqService.ACTION_TOGGLE_NORMAL) }
            asButton(this)
        })

        // EQ card
        val eq = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(28, cGlass, cGlassStroke)
            setPadding(dp(12), dp(16), dp(12), dp(14))
            alpha = if (isPowerOn()) 1f else 0.55f
        }
        curveView = EasyCurveView(this).also { it.gains = model.activeGains; eq.addView(it, LinearLayout.LayoutParams(-1, dp(92))) }
        eq.addView(compareButton(), LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })

        // Bass / Mids / Treble: one group of wide sliders at a time, so a fingertip only lands on one.
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = round(18, 0x4D000000, 0)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        listOf(R.string.group_bass, R.string.group_mids, R.string.group_treble).forEachIndexed { gi, label ->
            val on = gi == group
            tabs.addView(text(getString(label), 15f, if (on) cBg else 0xFFD8D8D8.toInt(), bold = true).apply {
                gravity = Gravity.CENTER
                background = if (on) round(14, cLight, 0) else null
                setOnClickListener { if (group != gi) { group = gi; render() } }
                asButton(this)
                ViewCompat.setStateDescription(this, getString(if (on) R.string.on else R.string.off_2))
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        eq.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(12) })

        bandsView = EasyBandsView(this).also { v ->
            v.gains = model.activeGains; v.group = group
            v.onDragStart = { undoSnap = model.snapshot() }
            v.onChange = { i, g ->
                model.editDraft { it[i] = g }
                curveView?.gains = model.activeGains
                queueApply()
            }
            // Rebuild after the slider has finished its own touch handling.
            v.onDragEnd = { commit(); handler.post { render() } }
            eq.addView(v, LinearLayout.LayoutParams(-1, dp(360)))
        }

        val actions = row(gap = 10).apply { setPadding(0, dp(12), 0, 0) }
        // Saved: Reset · Undo · Save as preset.  Draft: Discard · Undo · Save (update or save as new).
        if (draft) actions.addView(pill(getString(R.string.easy_discard), Style.DANGER) { discard() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        else actions.addView(pill(getString(R.string.easy_reset), Style.DANGER) { reset() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(pill(getString(R.string.easy_undo), Style.OUTLINE) { undo() }.apply { alpha = if (undoSnap != null) 1f else 0.4f }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(pill(getString(if (draft) R.string.easy_save else R.string.easy_save_as), Style.PRIMARY) { saveFlow(null) }, LinearLayout.LayoutParams(0, dp(48), 1.4f))
        eq.addView(actions)
        body.addView(eq)

        // Volume boost
        body.addView(boostCard(dev?.name ?: getString(R.string.easy_this_device)).apply {
            (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(16)
        })
    }

    /**
     * Before/after: while pressed the service plays the sound flat (no EQ,
     * no boost); letting go brings it back. Press-and-hold, not a toggle, so
     * the EQ can't be left off by accident.
     */
    private fun compareButton(): View {
        val idle = getString(R.string.compare_hold)
        val btn = pill(idle, Style.OUTLINE) {}
        btn.contentDescription = getString(R.string.compare_hold_desc)
        btn.setOnClickListener(null)
        btn.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    val svc = service
                    if (svc == null || !isPowerOn()) {
                        Toast.makeText(this, R.string.compare_needs_eq, Toast.LENGTH_SHORT).show()
                        return@setOnTouchListener true
                    }
                    v.parent?.requestDisallowInterceptTouchEvent(true) // keep the scroll view from stealing it
                    svc.setCompareOriginal(true); comparing = true
                    btn.text = getString(R.string.compare_playing)
                    btn.background = round(16, cLight, 0); btn.setTextColor(cBg)
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    if (comparing) {
                        stopCompare()
                        btn.text = idle
                        btn.background = round(16, 0x0FFFFFFF, 0x29FFFFFF); btn.setTextColor(cText)
                        if (e.actionMasked == android.view.MotionEvent.ACTION_UP) v.performClick()
                    }
                }
            }
            true
        }
        return btn
    }

    private var comparing = false

    private fun sendToService(action: String) {
        try { startService(Intent(this, EqService::class.java).setAction(action)) } catch (_: Exception) {}
    }

    private fun stopCompare() {
        if (!comparing) return
        comparing = false
        service?.setCompareOriginal(false)
    }

    private fun reset() {
        undoSnap = model.snapshot()
        model.editDraft { it.fill(0f) }
        commit(); render()
        snack(getString(R.string.easy_reset_done), getString(R.string.easy_undo)) { undo() }
    }

    private fun undo() {
        val snap = undoSnap ?: return
        model.restore(snap); undoSnap = null
        commit(); render()
    }

    private fun discard() {
        undoSnap = model.snapshot()
        model.discardDraft()
        commit(); render()
        snack(getString(R.string.easy_discarded), getString(R.string.easy_undo)) { undo() }
    }

    /**
     * Save what's playing. A draft of your own preset offers Update or Save as new; a built-in
     * (or no draft) goes straight to Save as new. [after] runs once something was saved.
     */
    private fun saveFlow(after: (() -> Unit)?) {
        val p = model.activePreset
        if (!model.hasDraft || p.builtIn) { showSaveSheet(after); return }
        sheet(getString(R.string.easy_save_choice_title), getString(R.string.easy_save_choice_sub), { c, d ->
            c.addView(pill(getString(R.string.easy_update_preset, pname(p)), Style.PRIMARY) {
                model.saveDraftToPreset(); commit(); d.dismiss(); render()
                snack(getString(R.string.easy_updated, pname(p)), null, null)
                after?.invoke()
            }, LinearLayout.LayoutParams(-1, dp(52)))
            c.addView(pill(getString(R.string.easy_save_new), Style.OUTLINE) {
                d.dismiss(); showSaveSheet(after)
            }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(10) })
        })
    }

    /** Before anything that leaves the draft (another sound, another preset): ask to save it first. */
    private fun leaveDraft(action: () -> Unit) {
        if (!model.hasDraft) { action(); return }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.easy_unsaved_title)
            .setMessage(getString(R.string.easy_unsaved_body, pname(model.activePreset)))
            .setPositiveButton(R.string.easy_save) { _, _ -> saveFlow(after = action) }
            .setNegativeButton(R.string.easy_discard) { _, _ -> model.discardDraft(); commit(); action() }
            .setNeutralButton(R.string.easy_keep_editing) { _, _ -> render() }
            .setOnCancelListener { render() }
            .show()
    }

    private fun boostCard(deviceName: String): LinearLayout {
        val card = column(24)
        val head = row(gap = 8)
        head.addView(text(getString(R.string.volume_boost), 17f, cText, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        val value = text("", 22f, cText, bold = true)
        head.addView(value)
        card.addView(head)
        card.addView(text(getString(R.string.easy_boost_for, deviceName), 13f, cSub).apply { setPadding(0, dp(4), 0, 0) })
        val warn = text(getString(R.string.volume_boost_warning), 13f, cWarn)
        fun show(p: Int) {
            value.text = if (p == 0) getString(R.string.volume_boost_off) else getString(R.string.volume_boost_value, p)
            warn.visibility = if (p >= 70) View.VISIBLE else View.GONE
        }
        val slider = slider(0f, 100f, 5f, model.activeBoost.toFloat()).apply {
            contentDescription = getString(R.string.volume_boost)
            setLabelFormatter { getString(R.string.volume_boost_value, it.toInt()) }
            // Text follows the finger; the boost is saved and applied once, when the finger lifts.
            addOnChangeListener { _, v, fromUser -> if (fromUser) show(v.toInt()) }
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(s: Slider) {}
                override fun onStopTrackingTouch(s: Slider) { model.setBoost(s.value.toInt()); commit() }
            })
        }
        card.addView(slider, LinearLayout.LayoutParams(-1, dp(48)))
        card.addView(warn)
        show(model.activeBoost)
        return card
    }

    // ================= Devices =================

    private fun buildDevices() {
        body.addView(switchCard(getString(R.string.easy_remember), getString(R.string.easy_remember_desc), model.remember) { on ->
            leaveDraft { model.remember = on; commit(); render() }
        })
        body.addView(sectionLabel(getString(R.string.easy_devices_used)))
        val list = model.devices.sortedWith(compareByDescending<EasyModel.Device> { it.key == model.currentKey }.thenByDescending { it.lastSeen })
        if (list.isEmpty()) body.addView(text(getString(R.string.easy_no_devices), 14f, cSub).apply { setPadding(dp(6), dp(4), dp(6), 0) })
        for (d in list) {
            val now = d.key == model.currentKey
            val card = row(gap = 14).apply {
                background = round(22, cGlass, if (now) 0x739BE3B0 else cGlassStroke)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                setOnClickListener { showDeviceSheet(d.key) }
                asButton(this)
            }
            card.addView(iconBox(iconFor(d.kind)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(d.name, 16f, cText, bold = true))
            col.addView(text(if (now) getString(R.string.easy_playing_now) else lastUsed(d.lastSeen), 13f, if (now) cOk else cMuted))
            col.addView(text(getString(R.string.easy_device_summary, pname(model.preset(d.presetId)), boostText(d.boost)), 13f, 0xFFC8C8C8.toInt()))
            card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(EasyIconView(this, EasyIconView.CHEVRON_RIGHT, 20).apply { color = 0xFF9A9A9A.toInt() })
            body.addView(card, spaced())
        }
    }

    // ================= Presets =================

    private fun buildPresets() {
        body.addView(sectionLabel(getString(R.string.easy_your_sounds)))
        if (model.customPresets.isEmpty()) body.addView(text(getString(R.string.easy_no_presets), 14f, cSub).apply { setPadding(dp(6), 0, dp(6), dp(8)) })
        for (p in model.customPresets) body.addView(presetCard(p), spaced())
        body.addView(pill(getString(R.string.easy_save_current), Style.DASHED) { showSaveSheet() }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(4) })
        body.addView(sectionLabel(getString(R.string.easy_built_in)))
        for (p in model.builtInPresets) body.addView(presetCard(p), spaced())
    }

    private fun presetCard(p: EasyModel.Preset): View {
        val card = row(gap = 14).apply {
            background = round(22, cGlass, cGlassStroke)
            setPadding(dp(14), dp(12), dp(16), dp(12))
            setOnClickListener { showPresetSheet(p.id) }
            asButton(this)
        }
        card.addView(miniCurve(p.gains, if (p.builtIn) 0xFFBDBDBD.toInt() else cLight), LinearLayout.LayoutParams(dp(88), dp(44)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(pname(p), 16f, cText, bold = true))
        col.addView(text(usedBy(p), 13f, cSub))
        card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        return card
    }

    private fun usedBy(p: EasyModel.Preset): String {
        val u = model.devicesUsing(p.id).map { it.name }
        return if (u.isEmpty()) getString(R.string.easy_not_used) else getString(R.string.easy_used_on, u.joinToString(", "))
    }

    // ================= Settings =================

    private fun buildSettings() {
        body.addView(switchCard(getString(R.string.easy_mode), getString(R.string.easy_settings_easy_desc), true) { on ->
            if (!on) { eqPrefs.setEasyMode(false); openAdvanced() }
        })
        body.addView(switchCard(getString(R.string.loudness_title), getString(R.string.loudness_desc), eqPrefs.isLoudnessEnabled()) { on ->
            eqPrefs.setLoudnessEnabled(on)
        }, spaced(12))
        soundCheckBox = column(24).also { body.addView(it, spaced(12)) }
        refreshSoundCheck()

        // Problem report: settings, attached effects and the app's log in one copyable text.
        val report = column(24)
        report.addView(text(getString(R.string.report_title), 17f, cText, bold = true))
        report.addView(text(getString(R.string.report_desc), 13f, cSub).apply { setPadding(0, dp(4), 0, dp(10)) })
        val reportButtons = row(gap = 10)
        reportButtons.addView(pill(getString(R.string.report_copy), Style.PRIMARY) { buildReport(share = false) }, LinearLayout.LayoutParams(0, dp(48), 1f))
        reportButtons.addView(pill(getString(R.string.report_share), Style.OUTLINE) { buildReport(share = true) }, LinearLayout.LayoutParams(0, dp(48), 1f))
        report.addView(reportButtons)
        body.addView(report, spaced(12))

        val misc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(24, cGlass, cGlassStroke) }
        misc.addView(listRow(getString(R.string.easy_backup_export), "") { exportLauncher.launch("Trblwave-backup.json") })
        misc.addView(listRow(getString(R.string.easy_backup_import), "") { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) })
        misc.addView(listRow(getString(R.string.easy_language), "") { startActivity(Intent(this, LanguageActivity::class.java)) })
        misc.addView(listRow(getString(R.string.easy_about), BuildConfig.VERSION_NAME, null))
        body.addView(misc, spaced(12))
    }

    private fun refreshSoundCheck() {
        val box = soundCheckBox ?: return
        box.removeAllViews()
        box.addView(text(getString(R.string.sound_check), 17f, cText, bold = true))
        val detect = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val deep = checkSelfPermission("android.permission.DUMP") == PackageManager.PERMISSION_GRANTED
        val fixOn = eqPrefs.getOutputSessionCompatibility()
        val attached = service?.sessionEffects?.getAttachedPackages().orEmpty()
        val reaching = when {
            !isPowerOn() -> getString(R.string.sound_check_power_off)
            !fixOn -> getString(R.string.sound_check_whole_phone)
            attached.isEmpty() -> getString(R.string.sound_check_reaching_none)
            else -> getString(R.string.sound_check_reaching, attached.joinToString(", ") { appLabel(it) })
        }
        val good = isPowerOn() && (!fixOn || attached.isNotEmpty())
        box.addView(row(gap = 10).apply {
            background = round(16, if (good) 0x1A78DC96 else 0x14FFFFFF, if (good) 0x4D78DC96 else cGlassStroke)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            if (good) addView(EasyIconView(this@EasyActivity, EasyIconView.CHECK, 22).apply { color = cOk })
            addView(text(reaching, 14f, if (good) 0xFFC9F1D4.toInt() else cText), LinearLayout.LayoutParams(0, -2, 1f))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        box.addView(statusRow(getString(R.string.sound_check_detect),
            getString(if (detect) R.string.sound_check_detect_ok else R.string.sound_check_detect_missing), detect) {
            try { startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            catch (_: Throwable) { Toast.makeText(this, R.string.could_not_open_notification_access, Toast.LENGTH_SHORT).show() }
        })
        box.addView(statusRow(getString(R.string.sound_check_deep),
            getString(if (deep) R.string.sound_check_deep_ok else R.string.sound_check_deep_missing), deep) { showDeepDetectSteps() })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val bt = com.bearinmind.equalizer314.audio.BluetoothBatteryTracker.hasPermission(this)
            box.addView(statusRow(getString(R.string.sound_check_battery),
                getString(if (bt) R.string.sound_check_battery_ok else R.string.sound_check_battery_missing), bt) { askBluetoothPermission(fromUser = true) })
        }
        val pixelHint = if (Build.MANUFACTURER.equals("Google", true) && !fixOn) " " + getString(R.string.headphones_fix_pixel_hint) else ""
        box.addView(switchRow(getString(R.string.headphones_fix), getString(R.string.headphones_fix_desc) + pixelHint, fixOn) { on ->
            setHeadphonesFix(on, detect)
        })
        box.addView(text(getString(R.string.refresh_eq_desc), 13f, cSub).apply { setPadding(0, dp(12), 0, dp(8)) })
        box.addView(pill(getString(R.string.refresh_eq), Style.OUTLINE) { refreshEq() }, LinearLayout.LayoutParams(-1, dp(48)))
    }

    /** Gather the problem report off the main thread, then copy it or open the share sheet. */
    private fun buildReport(share: Boolean) {
        snack(getString(R.string.report_building), null, null)
        val svc = service
        Thread {
            val text = runCatching { DiagnosticsReport.build(applicationContext, svc) }
                .getOrElse { "Trblwave problem report failed: ${it.message}" }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (share) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Trblwave problem report")
                        .putExtra(Intent.EXTRA_TEXT, text)
                    startActivity(Intent.createChooser(send, getString(R.string.report_share)))
                } else {
                    (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                        ?.setPrimaryClip(ClipData.newPlainText("Trblwave problem report", text))
                    snack(getString(R.string.report_copied), null, null)
                }
            }
        }.start()
    }

    /** Rebuild every EQ effect from scratch, the same clean start that reconnecting the earbuds gives. */
    private fun refreshEq() {
        if (!isPowerOn()) { Toast.makeText(this, R.string.refresh_eq_off, Toast.LENGTH_SHORT).show(); return }
        try { startService(Intent(this, EqService::class.java).setAction(EqService.ACTION_REFRESH_EFFECTS)) } catch (_: Exception) {}
        snack(getString(R.string.refresh_eq_done), null, null)
        handler.postDelayed({ if (tab == Tab.SETTINGS) refreshSoundCheck() }, 800L)
    }

    /** Headphones fix = per-app effects with System-wide routing (Session-based leaves unbound apps without EQ). */
    private fun setHeadphonesFix(on: Boolean, detect: Boolean) {
        if (on == eqPrefs.getOutputSessionCompatibility()) return
        if (on) {
            eqPrefs.saveAudioRoutingMode(0)
            if (!detect) Toast.makeText(this, R.string.headphones_fix_needs_detect, Toast.LENGTH_LONG).show()
        }
        eqPrefs.setOutputSessionCompatibility(on)
        val i = Intent(this, EqService::class.java).setAction(EqService.ACTION_APPLY_ROUTING_MODE)
        try { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i) } catch (_: Throwable) {}
        handler.postDelayed({ refreshSoundCheck() }, 600L)
    }

    private fun showDeepDetectSteps() {
        val cmd = "adb shell pm grant $packageName android.permission.DUMP"
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(TextView(this).apply { setText(R.string.deep_detect_body); textSize = 15f })
        box.addView(TextView(this).apply {
            text = cmd; textSize = 14f; typeface = Typeface.MONOSPACE; setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12)); setBackgroundColor(0x22FFFFFF)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.deep_detect_title)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(R.string.deep_detect_copy) { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("adb", cmd))
                Toast.makeText(this, R.string.adb_command_copied, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    // ================= sheets =================

    private fun sheet(titleText: String, sub: String, fill: (LinearLayout, BottomSheetDialog) -> Unit, onDismiss: (() -> Unit)? = null) {
        val dialog = BottomSheetDialog(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF0242428.toInt()); setStroke(dp(1), cGlassStroke)
                cornerRadii = floatArrayOf(dp(30).toFloat(), dp(30).toFloat(), dp(30).toFloat(), dp(30).toFloat(), 0f, 0f, 0f, 0f)
            }
            setPadding(dp(18), dp(10), dp(18), dp(28))
        }
        content.addView(View(this).apply { background = round(3, 0x4DFFFFFF, 0) }, LinearLayout.LayoutParams(dp(40), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(10) })
        content.addView(text(titleText, 22f, cText, bold = true))
        if (sub.isNotEmpty()) content.addView(text(sub, 14f, cSub).apply { setPadding(0, dp(4), 0, dp(12)) })
        fill(content, dialog)
        dialog.setContentView(ScrollView(this).apply { addView(content) })
        dialog.setOnShowListener {
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.setBackgroundColor(Color.TRANSPARENT)
        }
        dialog.setOnDismissListener { onDismiss?.invoke() }
        dialog.show()
    }

    /** Preset picker for [key] (null = the device playing now). */
    private fun pickList(parent: LinearLayout, key: String?, dialog: BottomSheetDialog) {
        val current = if (key == null) model.activePreset.id else model.device(key)?.presetId
        for (p in model.customPresets + model.builtInPresets) {
            val on = p.id == current
            val item = row(gap = 12).apply {
                background = round(16, if (on) 0x1AFFFFFF else 0x08FFFFFF, if (on) 0x80FFFFFF.toInt() else 0x1AFFFFFF)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                minimumHeight = dp(56)
                setOnClickListener {
                    val go = {
                        if (key == null) model.selectPreset(p.id) else model.setDevicePreset(key, p.id)
                        commit(); render()
                    }
                    dialog.dismiss()
                    if (key == null || key == model.currentKey) leaveDraft(go) else go()
                }
                asButton(this)
                ViewCompat.setStateDescription(this, getString(if (on) R.string.on else R.string.off_2))
            }
            item.addView(miniCurve(p.gains, cLight), LinearLayout.LayoutParams(dp(64), dp(32)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(pname(p), 15f, cText, bold = true))
            col.addView(text(if (p.builtIn) getString(R.string.easy_built_in) else usedBy(p), 13f, cSub))
            item.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) cLight else Color.TRANSPARENT); setStroke(dp(2), 0xFFD8D8D8.toInt()) }
            }, LinearLayout.LayoutParams(dp(20), dp(20)))
            parent.addView(item, spaced(8))
        }
    }

    private fun showPickSheet(key: String?) {
        val name = (if (key == null) model.currentDevice?.name else model.device(key)?.name) ?: getString(R.string.easy_this_device)
        sheet(getString(R.string.easy_pick_title, name), getString(R.string.easy_pick_sub), { c, d -> pickList(c, key, d) })
    }

    private fun showDeviceSheet(key: String) {
        val d = model.device(key) ?: return
        val status = if (key == model.currentKey) getString(R.string.easy_playing_now) else lastUsed(d.lastSeen)
        sheet(d.name, getString(R.string.easy_device_sub, kindText(d.kind), status), { c, dialog ->
            pickList(c, key, dialog)
            val head = row(gap = 8).apply { setPadding(0, dp(10), 0, 0) }
            head.addView(text(getString(R.string.easy_device_boost), 15f, cText, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            val v = text(boostText(d.boost), 15f, cText, bold = true)
            head.addView(v)
            c.addView(head)
            c.addView(slider(0f, 100f, 5f, d.boost.toFloat()).apply {
                contentDescription = getString(R.string.easy_device_boost)
                setLabelFormatter { getString(R.string.volume_boost_value, it.toInt()) }
                addOnChangeListener { _, value, fromUser -> if (fromUser) v.text = boostText(value.toInt()) }
                addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                    override fun onStartTrackingTouch(s: Slider) {}
                    override fun onStopTrackingTouch(s: Slider) { model.setDeviceBoost(key, s.value.toInt()); commit() }
                })
            }, LinearLayout.LayoutParams(-1, dp(48)))
            c.addView(pill(getString(R.string.easy_forget), Style.DANGER) {
                model.forgetDevice(key); commit(); dialog.dismiss(); render()
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        }, onDismiss = { render() })
    }

    private fun showPresetSheet(id: String) {
        val p = model.preset(id)
        var nameField: EditText? = null
        sheet(pname(p), getString(if (p.builtIn) R.string.easy_preset_builtin_sub else R.string.easy_preset_custom_sub), { c, dialog ->
            c.addView(miniCurve(p.gains, cLight).apply { background = round(14, 0x40000000, 0) }, LinearLayout.LayoutParams(-1, dp(70)))
            if (!p.builtIn) {
                c.addView(text(getString(R.string.easy_preset_name), 15f, cText, bold = true).apply { setPadding(0, dp(14), 0, dp(6)) })
                val err = text("", 13f, cWarn).apply { visibility = View.GONE }
                nameField = nameInput(p.name) { s ->
                    val prob = model.nameProblem(s, exceptId = p.id)
                    err.visibility = if (prob != null) View.VISIBLE else View.GONE
                    err.text = problemText(prob)
                }
                c.addView(nameField, LinearLayout.LayoutParams(-1, dp(54)))
                c.addView(err)
            }
            c.addView(text(getString(R.string.easy_use_on), 15f, cText, bold = true).apply { setPadding(0, dp(14), 0, dp(6)) })
            for (d in model.devices) {
                val box = MaterialCheckBox(this).apply {
                    text = d.name; setTextColor(cText); textSize = 15f
                    isChecked = d.presetId == p.id
                    buttonTintList = ColorStateList.valueOf(cLight)
                    minHeight = dp(52)
                    setOnCheckedChangeListener { _, _ -> }
                }
                box.setOnCheckedChangeListener { _, checked ->
                    val keys = model.devicesUsing(p.id).map { it.key }.toMutableSet()
                    if (checked) keys.add(d.key) else keys.remove(d.key)
                    model.assignDevices(p.id, keys); commit()
                }
                c.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
            }
            c.addView(text(getString(R.string.easy_untick_note), 13f, cMuted).apply { setPadding(0, dp(4), 0, dp(12)) })
            val here = model.currentDevice?.name ?: getString(R.string.easy_this_device)
            c.addView(pill(getString(R.string.easy_use_now, here), Style.PRIMARY) {
                dialog.dismiss()
                leaveDraft { model.selectPreset(p.id); commit(); tab = Tab.SOUND; render() }
            }, LinearLayout.LayoutParams(-1, dp(52)))
            if (!p.builtIn) c.addView(pill(getString(R.string.easy_delete_preset), Style.DANGER) {
                val n = p.name
                undoSnap = model.snapshot()
                model.deletePreset(p.id); commit(); dialog.dismiss(); render()
                snack(getString(R.string.easy_deleted, n), getString(R.string.easy_undo)) { undo() }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        }, onDismiss = {
            // A valid new name is kept when the sheet closes.
            nameField?.text?.toString()?.let { n -> if (n.trim() != p.name && model.renamePreset(p.id, n)) commit() }
            render()
        })
    }

    private fun showSaveSheet(after: (() -> Unit)? = null) {
        val gains = model.activeGains.copyOf()
        val here = model.currentDevice?.name ?: getString(R.string.easy_this_device)
        sheet(getString(R.string.easy_save_title), getString(R.string.easy_save_sub), { c, dialog ->
            c.addView(miniCurve(gains, cLight).apply { background = round(14, 0x40000000, 0) }, LinearLayout.LayoutParams(-1, dp(70)))
            c.addView(text(getString(R.string.easy_preset_name), 15f, cText, bold = true).apply { setPadding(0, dp(14), 0, dp(6)) })
            val err = text("", 13f, cWarn).apply { visibility = View.GONE }
            lateinit var save: View
            val field = nameInput(model.suggestName(getString(R.string.easy_my_sound))) { s ->
                val prob = model.nameProblem(s)
                err.visibility = if (prob != null) View.VISIBLE else View.GONE
                err.text = problemText(prob)
                save.alpha = if (prob == null) 1f else 0.45f
            }
            c.addView(field, LinearLayout.LayoutParams(-1, dp(54)))
            c.addView(err)
            val useHere = MaterialCheckBox(this).apply {
                text = getString(R.string.easy_use_here, here); setTextColor(cText); textSize = 15f
                isChecked = true; buttonTintList = ColorStateList.valueOf(cLight); minHeight = dp(52)
            }
            c.addView(useHere, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            val buttons = row(gap = 10).apply { setPadding(0, dp(10), 0, 0) }
            buttons.addView(pill(getString(R.string.cancel), Style.OUTLINE) { dialog.dismiss() }, LinearLayout.LayoutParams(0, dp(52), 1f))
            save = pill(getString(R.string.easy_save), Style.PRIMARY) {
                val name = field.text.toString()
                if (model.nameProblem(name) != null) return@pill
                val p = model.addPreset(name, gains, useHere.isChecked) ?: return@pill
                // Saved elsewhere, so the draft's changes are kept in the new preset.
                if (!useHere.isChecked) model.discardDraft()
                commit(); dialog.dismiss(); render()
                snack(getString(R.string.easy_saved, p.name), null, null)
                after?.invoke()
            }
            buttons.addView(save, LinearLayout.LayoutParams(0, dp(52), 1.4f))
            c.addView(buttons)
            field.setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_DONE) { save.performClick(); true } else false }
            field.requestFocus(); field.selectAll()
        })
    }

    private fun problemText(p: EasyModel.NameProblem?): String = when (p) {
        EasyModel.NameProblem.EMPTY -> getString(R.string.easy_name_empty)
        EasyModel.NameProblem.TAKEN -> getString(R.string.easy_name_taken)
        null -> ""
    }

    // ================= first launch =================

    private fun buildWelcome() {
        val w = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(56), dp(24), dp(32)) }
        root.addView(w, FrameLayout.LayoutParams(-1, -1))
        ViewCompat.setOnApplyWindowInsetsListener(w) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(24), dp(40) + b.top, dp(24), dp(24) + b.bottom); insets
        }
        w.addView(text("Trblwave", 20f, 0xFFCFCFCF.toInt(), bold = true))
        w.addView(text(getString(R.string.easy_choice_title), 32f, cText, bold = true).apply { setPadding(0, dp(28), 0, dp(10)) })
        w.addView(text(getString(R.string.easy_welcome_sub), 15f, cSub).apply { setPadding(0, 0, 0, dp(20)) })
        lateinit var easyCard: LinearLayout
        lateinit var advCard: LinearLayout
        fun paint() {
            easyCard.background = round(24, cGlass, if (welcomeChoiceEasy) cLight else cGlassStroke, strokeDp = 2)
            advCard.background = round(24, cGlass, if (!welcomeChoiceEasy) cLight else cGlassStroke, strokeDp = 2)
        }
        fun option(icon: String, titleRes: Int, descRes: Int, badge: Boolean, pick: () -> Unit): LinearLayout = row(gap = 16).apply {
            gravity = Gravity.TOP
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(EasyIconView(this@EasyActivity, icon, 36))
            val col = LinearLayout(this@EasyActivity).apply { orientation = LinearLayout.VERTICAL }
            val head = row(gap = 8)
            head.addView(text(getString(titleRes), 19f, cText, bold = true))
            if (badge) head.addView(text(getString(R.string.easy_recommended), 12f, cBg, bold = true).apply {
                background = round(99, cLight, 0); setPadding(dp(8), dp(2), dp(8), dp(2))
            })
            col.addView(head)
            col.addView(text(getString(descRes), 15f, cSub).apply { setPadding(0, dp(6), 0, 0) })
            addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            setOnClickListener { pick(); paint() }
            asButton(this)
        }
        easyCard = option(EasyIconView.EASY, R.string.easy_choice_easy, R.string.easy_welcome_easy_desc, false) { welcomeChoiceEasy = true }
        advCard = option(EasyIconView.ADVANCED, R.string.easy_choice_advanced, R.string.easy_welcome_adv_desc, false) { welcomeChoiceEasy = false }
        w.addView(easyCard, spaced(14))
        w.addView(advCard, spaced(14))
        paint()
        w.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        w.addView(pill(getString(R.string.easy_continue), Style.PRIMARY) {
            eqPrefs.setEasyModeAsked()
            eqPrefs.setEasyMode(welcomeChoiceEasy)
            if (!welcomeChoiceEasy) { openAdvanced(); return@pill }
            root.removeView(w)
            buildApp()
        }, LinearLayout.LayoutParams(-1, dp(56)))
    }

    // ================= small helpers =================

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(radiusDp: Int, fill: Int, stroke: Int, strokeDp: Int = 1) = GradientDrawable().apply {
        cornerRadius = dp(radiusDp).toFloat(); setColor(fill)
        if (stroke != 0) setStroke(dp(strokeDp), stroke)
    }

    private fun text(s: String, sizeSp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = sizeSp; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }

    private fun row(gap: Int) = object : LinearLayout(this) {}.apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = GradientDrawable().apply { setSize(dp(gap), 1) }
    }

    private fun column(radius: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = round(radius, cGlass, cGlassStroke)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    private fun spaced(top: Int = 10) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun sectionLabel(s: String) = text(s, 13f, cMuted).apply { setPadding(dp(6), dp(18), dp(6), dp(2)) }

    /** Clickable views read as buttons to TalkBack. */
    private fun asButton(v: View) {
        v.isClickable = true; v.isFocusable = true
        val ta = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        v.foreground = ta.getDrawable(0); ta.recycle()
        ViewCompat.setAccessibilityDelegate(v, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
            }
        })
    }

    private enum class Style { PRIMARY, OUTLINE, DANGER, DASHED }

    private fun pill(label: String, style: Style, onClick: () -> Unit): TextView = text(label, 15f, when (style) {
        Style.PRIMARY -> cBg; Style.DANGER -> cWarn; else -> cText
    }, bold = true).apply {
        gravity = Gravity.CENTER
        background = when (style) {
            Style.PRIMARY -> round(16, cLight, 0)
            Style.OUTLINE -> round(16, 0x0FFFFFFF, 0x29FFFFFF)
            Style.DANGER -> round(16, 0x14FF7878, 0x59FF8C8C)
            Style.DASHED -> round(18, 0, 0).apply { setStroke(dp(1), 0x4DFFFFFF, dp(6).toFloat(), dp(4).toFloat()) }
        }
        setOnClickListener { onClick() }
        asButton(this)
    }


    private fun iconBox(path: String) = FrameLayout(this).apply {
        background = round(16, 0x1AFFFFFF, 0)
        addView(EasyIconView(this@EasyActivity, path, 26), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }

    private fun miniCurve(gains: FloatArray, color: Int) = EasyCurveView(this, mini = true).apply {
        this.gains = gains; lineColor = color
        background = round(12, 0x40000000, 0)
    }

    private fun slider(from: Float, to: Float, step: Float, value: Float) = Slider(this).apply {
        valueFrom = from; valueTo = to; stepSize = step
        this.value = value.coerceIn(from, to)
        thumbTintList = ColorStateList.valueOf(cLight)
        trackActiveTintList = ColorStateList.valueOf(0xFFD0D0D0.toInt())
        trackInactiveTintList = ColorStateList.valueOf(0x33FFFFFF)
        haloTintList = ColorStateList.valueOf(0x22FFFFFF)
        isTickVisible = false
    }

    private fun switchCard(titleText: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): View =
        column(22).also { it.addView(switchRow(titleText, desc, checked, onChange)) }

    private fun switchRow(titleText: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val r = row(gap = 14).apply { minimumHeight = dp(56); setPadding(0, dp(6), 0, dp(2)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(titleText, 16f, cText, bold = true))
        col.addView(text(desc, 13f, cSub).apply { setPadding(0, dp(3), 0, 0) })
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val sw = MaterialSwitch(this).apply {
            isChecked = checked; contentDescription = titleText
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(cBg, 0xFF8A8A8A.toInt()))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(cLight, 0x33FFFFFF))
            setOnCheckedChangeListener { _, c -> onChange(c) }
        }
        r.addView(sw)
        r.setOnClickListener { sw.toggle() }
        return r
    }

    private fun statusRow(label: String, status: String, ok: Boolean, onTap: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56); setPadding(0, dp(8), 0, dp(8))
            addView(text(label, 15f, cText))
            addView(text(status, 13f, if (ok) cOk else cWarn))
            setOnClickListener { onTap() }
            asButton(this)
        }

    private fun listRow(label: String, value: String, onTap: (() -> Unit)?): View = row(gap = 8).apply {
        setPadding(dp(16), 0, dp(16), 0)
        minimumHeight = dp(56)
        addView(text(label, 15f, cText), LinearLayout.LayoutParams(0, -2, 1f))
        if (value.isNotEmpty()) addView(text(value, 15f, cSub))
        if (onTap != null) { addView(EasyIconView(this@EasyActivity, EasyIconView.CHEVRON_RIGHT, 18).apply { color = 0xFF9A9A9A.toInt() }); setOnClickListener { onTap() }; asButton(this) }
    }

    private fun nameInput(initial: String, onText: (String) -> Unit) = EditText(this).apply {
        setText(initial); setTextColor(cText); textSize = 17f
        setHintTextColor(cMuted); hint = getString(R.string.easy_preset_name)
        background = round(16, 0x4D000000, 0x4DFFFFFF)
        setPadding(dp(16), 0, dp(16), 0)
        isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(InputFilter.LengthFilter(30))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { onText(s?.toString().orEmpty()) }
        })
    }

    private fun snack(msg: String, action: String?, onAction: (() -> Unit)?) {
        val s = Snackbar.make(root, msg, Snackbar.LENGTH_LONG).setAnchorView(nav)
        if (action != null && onAction != null) s.setAction(action) { onAction() }
        s.show()
    }

    private fun pname(p: EasyModel.Preset): String = com.bearinmind.equalizer314.state.EasyNames.preset(this, p)

    private fun kindText(k: EasyModel.Kind?) = getString(when (k) {
        EasyModel.Kind.BLUETOOTH -> R.string.kind_bluetooth; EasyModel.Kind.USB -> R.string.kind_usb
        EasyModel.Kind.WIRED -> R.string.kind_wired; EasyModel.Kind.SPEAKER -> R.string.kind_speaker
        else -> R.string.kind_other
    })

    private fun iconFor(k: EasyModel.Kind?) = when (k) {
        EasyModel.Kind.BLUETOOTH, EasyModel.Kind.WIRED -> EasyIconView.HEADPHONES
        EasyModel.Kind.USB -> EasyIconView.USB
        EasyModel.Kind.SPEAKER -> EasyIconView.PHONE
        else -> EasyIconView.SPEAKER
    }

    private fun boostText(p: Int) = if (p == 0) getString(R.string.volume_boost_off) else getString(R.string.volume_boost_value, p)

    private fun lastUsed(t: Long): String =
        if (t <= 0L) "" else getString(R.string.easy_last_used, DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString())

    /** Soft gray shapes behind the glass panels. */
    private class BlobsView(c: Context) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            blob(canvas, w * 0.05f, h * 0.06f, w * 0.75f, 0x66474850)
            blob(canvas, w * 1.0f, h * 0.45f, w * 0.65f, 0x66363C44)
            blob(canvas, w * 0.25f, h * 1.0f, w * 0.75f, 0x5940404A)
        }
        private fun blob(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
            p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
    }
}
