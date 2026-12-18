package com.bearinmind.equalizer314.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.bearinmind.equalizer314.AudioOutputActivity
import com.bearinmind.equalizer314.R
import com.bearinmind.equalizer314.audio.EqService
import com.bearinmind.equalizer314.state.EqPreferencesManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar

/**
 * Trblwave's Easy mode, kept out of MainActivity so upstream changes still merge cleanly.
 *
 * Owns: the Easy mode switch row at the top of the EQ page, the first-launch
 * "Easy or Advanced?" question, a big labelled Reset/Undo/Redo/Save toolbar under
 * the graph (Curve mode), Quick sounds, Volume boost, Sound check and the
 * per-headphone shortcut. MainActivity supplies the EQ actions through [Host].
 */
class EasyModeController(
    private val activity: Activity,
    private val eqPrefs: EqPreferencesManager,
    private val host: Host,
) {
    interface Host {
        /** Easy mode switched: re-apply tabs and the expert-view visibility. */
        fun onEasyModeChanged(easy: Boolean)
        /** Curve mode: load [gains] at the Sliders frequencies, or reset every point to Normal when null. */
        fun applyCurve(gains: FloatArray?)
        /** Sliders mode: load [gains] (one per slider). */
        fun applySliderGains(gains: FloatArray)
        fun isSlidersMode(): Boolean
        fun undo()
        fun redo()
        fun openSavePresets()
        fun isPowerOn(): Boolean
        fun eqService(): EqService?
    }

    private val density = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private fun color(attr: Int, fallback: Int) = MaterialColors.getColor(activity, attr, fallback)

    private lateinit var switchRow: View
    private lateinit var easySwitch: MaterialSwitch
    private lateinit var toolbar: LinearLayout
    private lateinit var extras: LinearLayout
    private lateinit var quickCard: View
    private lateinit var headphoneCard: View

    private lateinit var boostValue: TextView
    private lateinit var boostWarning: TextView
    private lateinit var detectStatus: TextView
    private lateinit var deepStatus: TextView
    private lateinit var fixSwitch: MaterialSwitch
    private lateinit var fixHint: TextView
    private lateinit var reachingText: TextView

    // ---- setup ----

    /** Builds every Easy-mode view into the EQ page [column]: switch row first, toolbar after [graphCard], cards at the end. */
    fun bind(column: LinearLayout, graphCard: View) {
        switchRow = buildSwitchRow()
        column.addView(switchRow, 0)

        toolbar = buildToolbar()
        column.addView(toolbar, column.indexOfChild(graphCard) + 1)

        extras = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        }
        quickCard = buildQuickSounds()
        extras.addView(quickCard)
        extras.addView(buildVolumeBoost())
        extras.addView(buildSoundCheck())
        headphoneCard = buildPerHeadphone()
        extras.addView(headphoneCard)
        column.addView(extras)
        refresh()
    }

    /** First launch only: ask Easy or Advanced. Not cancellable, so the choice is always recorded. */
    fun askOnFirstLaunch() {
        if (eqPrefs.wasEasyModeAsked()) return
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.easy_choice_title)
            .setMessage(R.string.easy_choice_body)
            .setCancelable(false)
            .setPositiveButton(R.string.easy_choice_easy) { _, _ -> choose(true) }
            .setNegativeButton(R.string.easy_choice_advanced) { _, _ -> choose(false) }
            .show()
    }

    private fun choose(easy: Boolean) {
        eqPrefs.setEasyModeAsked()
        setEasy(easy)
    }

    private fun setEasy(easy: Boolean) {
        eqPrefs.setEasyMode(easy)
        if (easySwitch.isChecked != easy) easySwitch.isChecked = easy
        host.onEasyModeChanged(easy)
        applyVisibility()
    }

    /** Called after every EQ mode switch: the toolbar only belongs to Curve mode (Sliders has its own). */
    fun applyVisibility() {
        val easy = eqPrefs.isEasyMode()
        toolbar.visibility = if (easy && !host.isSlidersMode()) View.VISIBLE else View.GONE
        quickCard.visibility = if (easy) View.VISIBLE else View.GONE
        headphoneCard.visibility = if (easy) View.VISIBLE else View.GONE
    }

    /** Re-read every status (resume, session changes, power changes). */
    fun refresh() {
        if (!::extras.isInitialized) return
        easySwitch.isChecked = eqPrefs.isEasyMode()
        val pct = eqPrefs.getVolumeBoostPercent()
        updateBoostText(pct)
        refreshSoundCheck()
        applyVisibility()
    }

    // ---- switch row ----

    private fun buildSwitchRow(): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        }
        val label = TextView(activity).apply {
            text = activity.getString(R.string.easy_mode)
            textSize = 16f
            setTextColor(color(com.google.android.material.R.attr.colorOnSurface, 0xFFE2E2E2.toInt()))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        easySwitch = MaterialSwitch(activity).apply {
            isChecked = eqPrefs.isEasyMode()
            contentDescription = activity.getString(R.string.easy_mode)
            setOnCheckedChangeListener { _, checked ->
                if (checked != eqPrefs.isEasyMode()) {
                    eqPrefs.setEasyModeAsked()
                    setEasy(checked)
                }
            }
        }
        row.addView(label)
        row.addView(easySwitch)
        row.setOnClickListener { easySwitch.toggle() }
        return row
    }

    // ---- toolbar (Curve mode) ----

    private fun buildToolbar(): LinearLayout {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4); bottomMargin = dp(4) }
        }
        fun add(textRes: Int, onClick: () -> Unit, danger: Boolean = false) {
            bar.addView(bigButton(activity.getString(textRes), danger).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    marginStart = if (bar.childCount == 0) 0 else dp(6)
                }
                setOnClickListener { onClick() }
            })
        }
        add(R.string.easy_reset, { resetCurve() }, danger = true)
        add(R.string.easy_undo, { host.undo() })
        add(R.string.easy_redo, { host.redo() })
        add(R.string.easy_save, { host.openSavePresets() })
        return bar
    }

    private fun resetCurve() {
        host.applyCurve(null)
        Snackbar.make(toolbar, R.string.easy_reset_done, Snackbar.LENGTH_LONG)
            .setAction(R.string.easy_undo) { host.undo() }
            .show()
    }

    // ---- quick sounds ----

    /** One gain per Sliders frequency (31 Hz … 16 kHz), in dB. */
    private val quickSounds = listOf(
        R.string.easy_preset_normal to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        R.string.easy_preset_bass_boost to floatArrayOf(6f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
        R.string.easy_preset_clear_vocals to floatArrayOf(-2f, -2f, -1f, 0f, 1f, 3f, 4f, 3f, 1f, 0f),
        R.string.easy_preset_bright to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
        R.string.easy_preset_podcast to floatArrayOf(-6f, -4f, -2f, 0f, 2f, 4f, 4f, 2f, 0f, -2f),
    )

    private fun buildQuickSounds(): View {
        val body = card(R.string.easy_quick_sounds)
        val scroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        for ((nameRes, gains) in quickSounds) {
            row.addView(bigButton(activity.getString(nameRes)).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
                    .apply { marginEnd = dp(8) }
                setPadding(dp(18), 0, dp(18), 0)
                setOnClickListener {
                    if (host.isSlidersMode()) host.applySliderGains(gains) else host.applyCurve(gains)
                    Toast.makeText(activity, activity.getString(R.string.easy_preset_applied, activity.getString(nameRes)), Toast.LENGTH_SHORT).show()
                }
            })
        }
        scroll.addView(row)
        body.second.addView(scroll)
        return body.first
    }

    // ---- volume boost ----

    private fun buildVolumeBoost(): View {
        val (cardView, body) = card(R.string.volume_boost)
        boostValue = (cardView.tag as TextView)
        body.addView(text(R.string.volume_boost_desc, 14f, secondary = true))
        val slider = Slider(activity).apply {
            valueFrom = 0f; valueTo = 100f; stepSize = 5f
            value = eqPrefs.getVolumeBoostPercent().toFloat()
            contentDescription = activity.getString(R.string.volume_boost)
            setLabelFormatter { activity.getString(R.string.volume_boost_value, it.toInt()) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            addOnChangeListener { _, v, fromUser ->
                if (!fromUser) return@addOnChangeListener
                // The service listens to this pref and pushes the gain + limiter to every live effect.
                eqPrefs.saveVolumeBoostPercent(v.toInt())
                updateBoostText(v.toInt())
            }
        }
        body.addView(slider)
        boostWarning = text(R.string.volume_boost_warning, 14f, secondary = false).apply {
            setTextColor(0xFFE57373.toInt())
        }
        body.addView(boostWarning)
        return cardView
    }

    private fun updateBoostText(pct: Int) {
        boostValue.text = if (pct == 0) activity.getString(R.string.volume_boost_off)
        else activity.getString(R.string.volume_boost_value, pct)
        boostWarning.visibility = if (pct >= 70) View.VISIBLE else View.GONE
    }

    // ---- sound check ----

    private fun buildSoundCheck(): View {
        val (cardView, body) = card(R.string.sound_check)
        (cardView.tag as TextView).visibility = View.GONE

        reachingText = text(R.string.sound_check_reaching_none, 15f, secondary = false)
        body.addView(reachingText)

        detectStatus = statusRow(body, R.string.sound_check_detect) { openNotificationAccess() }
        deepStatus = statusRow(body, R.string.sound_check_deep) { showDeepDetectSteps() }

        val fixRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4) }
        }
        val fixTexts = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        fixTexts.addView(text(R.string.headphones_fix, 16f, secondary = false))
        fixHint = text(R.string.headphones_fix_desc, 14f, secondary = true)
        fixTexts.addView(fixHint)
        fixSwitch = MaterialSwitch(activity).apply {
            isChecked = eqPrefs.getOutputSessionCompatibility()
            contentDescription = activity.getString(R.string.headphones_fix)
            setOnCheckedChangeListener { _, checked -> setHeadphonesFix(checked) }
        }
        fixRow.addView(fixTexts)
        fixRow.addView(fixSwitch)
        fixRow.setOnClickListener { fixSwitch.toggle() }
        body.addView(fixRow)
        return cardView
    }

    /** One tappable status line: "Label" on top, the state below; the whole row opens the fix. */
    private fun statusRow(parent: LinearLayout, labelRes: Int, onTap: () -> Unit): TextView {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(56)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            val ta = activity.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = ta.getDrawable(0)
            ta.recycle()
            setPadding(0, dp(6), 0, dp(6))
            setOnClickListener { onTap() }
        }
        row.addView(text(labelRes, 16f, secondary = false))
        val status = text(R.string.sound_check_detect_missing, 14f, secondary = true)
        row.addView(status)
        parent.addView(row)
        return status
    }

    private fun hasNotificationAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)

    private fun hasDump(): Boolean =
        activity.checkSelfPermission("android.permission.DUMP") == PackageManager.PERMISSION_GRANTED

    fun refreshSoundCheck() {
        if (!::reachingText.isInitialized) return
        val detect = hasNotificationAccess()
        detectStatus.setText(if (detect) R.string.sound_check_detect_ok else R.string.sound_check_detect_missing)
        detectStatus.setTextColor(if (detect) okColor() else warnColor())
        val deep = hasDump()
        deepStatus.setText(if (deep) R.string.sound_check_deep_ok else R.string.sound_check_deep_missing)
        deepStatus.setTextColor(if (deep) okColor() else warnColor())

        val fixOn = eqPrefs.getOutputSessionCompatibility()
        if (fixSwitch.isChecked != fixOn) fixSwitch.isChecked = fixOn
        val pixel = Build.MANUFACTURER.equals("Google", true)
        fixHint.text = activity.getString(R.string.headphones_fix_desc) +
            if (pixel && !fixOn) " " + activity.getString(R.string.headphones_fix_pixel_hint) else ""

        reachingText.text = when {
            !host.isPowerOn() -> activity.getString(R.string.sound_check_power_off)
            !fixOn -> activity.getString(R.string.sound_check_whole_phone)
            else -> {
                val pkgs = host.eqService()?.sessionEffects?.getAttachedPackages().orEmpty()
                if (pkgs.isEmpty()) activity.getString(R.string.sound_check_reaching_none)
                else activity.getString(R.string.sound_check_reaching, pkgs.joinToString(", ") { appLabel(it) })
            }
        }
    }

    private fun appLabel(pkg: String): String = try {
        val pm = activity.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun okColor() = if (isLight()) 0xFF2E7D32.toInt() else 0xFF81C784.toInt()
    private fun warnColor() = if (isLight()) 0xFFC62828.toInt() else 0xFFE57373.toInt()
    private fun isLight() = (activity.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES

    /**
     * Headphones fix = "Audio output compatibility" with System-wide routing. Turning it on also
     * forces System-wide: in Session-based mode apps without their own preset get no EQ at all,
     * which looks exactly like the fix not working.
     */
    private fun setHeadphonesFix(on: Boolean) {
        if (on == eqPrefs.getOutputSessionCompatibility()) return
        if (on) {
            eqPrefs.saveAudioRoutingMode(0)
            if (!hasNotificationAccess()) {
                Toast.makeText(activity, R.string.headphones_fix_needs_detect, Toast.LENGTH_LONG).show()
            }
        }
        eqPrefs.setOutputSessionCompatibility(on)
        val intent = Intent(activity, EqService::class.java).setAction(EqService.ACTION_APPLY_ROUTING_MODE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) activity.startForegroundService(intent)
            else activity.startService(intent)
        } catch (_: Throwable) {
            // Service can't start right now; the pref is saved and used on the next EQ start.
        }
        refreshSoundCheck()
    }

    private fun openNotificationAccess() {
        try {
            activity.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Throwable) {
            Toast.makeText(activity, R.string.could_not_open_notification_access, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showDeepDetectSteps() {
        val cmd = "adb shell pm grant ${activity.packageName} android.permission.DUMP"
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        box.addView(text(R.string.deep_detect_body, 15f, secondary = false))
        box.addView(TextView(activity).apply {
            text = cmd
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFF333333.toInt()))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
        })
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.deep_detect_title)
            .setView(android.widget.ScrollView(activity).apply { addView(box) })
            .setPositiveButton(R.string.deep_detect_copy) { _, _ ->
                (activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.setPrimaryClip(ClipData.newPlainText("adb", cmd))
                Toast.makeText(activity, R.string.adb_command_copied, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---- per headphone ----

    private fun buildPerHeadphone(): View {
        val (cardView, body) = card(R.string.per_headphone)
        (cardView.tag as TextView).visibility = View.GONE
        body.addView(text(R.string.per_headphone_desc, 14f, secondary = true))
        cardView.isClickable = true
        cardView.setOnClickListener {
            activity.startActivity(Intent(activity, AudioOutputActivity::class.java))
        }
        return cardView
    }

    // ---- view helpers ----

    /** Card with a title row (title left, an optional value TextView right, kept in card.tag) and a body column. */
    private fun card(titleRes: Int): Pair<MaterialCardView, LinearLayout> {
        val cardView = MaterialCardView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) }
            radius = 16 * density
            cardElevation = 0f
            setCardBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainer, 0xFF1E1E1E.toInt()))
            strokeColor = color(com.google.android.material.R.attr.colorOutlineVariant, 0xFF444444.toInt())
            strokeWidth = dp(1)
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        titleRow.addView(TextView(activity).apply {
            text = activity.getString(titleRes)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(color(com.google.android.material.R.attr.colorOnSurface, 0xFFE2E2E2.toInt()))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val value = TextView(activity).apply {
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(color(com.google.android.material.R.attr.colorPrimary, 0xFFBB86FC.toInt()))
        }
        titleRow.addView(value)
        cardView.tag = value
        body.addView(titleRow)
        cardView.addView(body)
        return cardView to body
    }

    private fun text(res: Int, sizeSp: Float, secondary: Boolean) = TextView(activity).apply {
        text = activity.getString(res)
        textSize = sizeSp
        setTextColor(color(
            if (secondary) com.google.android.material.R.attr.colorOnSurfaceVariant else com.google.android.material.R.attr.colorOnSurface,
            if (secondary) 0xFFAAAAAA.toInt() else 0xFFE2E2E2.toInt(),
        ))
        setLineSpacing(0f, 1.15f)
    }

    private fun bigButton(label: String, danger: Boolean = false) =
        MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            textSize = 15f
            isAllCaps = false
            insetTop = 0; insetBottom = 0
            minWidth = 0; minimumWidth = 0
            cornerRadius = dp(12)
            setPadding(dp(8), 0, dp(8), 0)
            if (danger) setTextColor(warnColor())
            strokeColor = ColorStateList.valueOf(color(com.google.android.material.R.attr.colorOutline, 0xFF666666.toInt()))
        }
}
