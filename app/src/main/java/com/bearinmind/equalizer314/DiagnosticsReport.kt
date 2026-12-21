package com.bearinmind.equalizer314

import android.content.Context
import android.os.Build
import android.os.Process
import com.bearinmind.equalizer314.audio.AudioPolicyDumpParser
import com.bearinmind.equalizer314.audio.DynamicsProcessingManager
import com.bearinmind.equalizer314.audio.EqService
import com.bearinmind.equalizer314.state.EasyStore
import com.bearinmind.equalizer314.state.EqPreferencesManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Plain-text problem report for Settings → Problem report: settings, the active sound, what the
 * EQ is attached to, the audio effects Android has on each stream right now (needs the DUMP
 * grant), and this app's own recent log. Built off the main thread; kept under ~150 KB so it
 * fits the clipboard and a chat message.
 */
object DiagnosticsReport {

    private val APP_TAGS = Regex(
        "SessionEffectManager|EqService|PlaybackListenerSvc|DynamicsProcessing|RouteSwitch|AudioRouting|AudioPolicyDump|EffectDP",
    )
    private val EFFECT_LINES = Regex("(?i)effect|session|thread|underrun|uuid|output device|chain")

    fun build(context: Context, service: EqService?): String {
        val p = EqPreferencesManager(context)
        val sb = StringBuilder()
        fun line(s: String = "") { sb.append(s).append('\n') }
        fun section(t: String) { line(); line("== $t ==") }

        line("Trblwave problem report")
        line("Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        line("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        line("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")

        section("Settings")
        line("Easy mode: ${p.isEasyMode()}  Power: ${p.getPowerState()}  EQ curve on: ${p.getEqEnabled()}")
        line("Headphones fix: ${p.getOutputSessionCompatibility()}  Routing mode: ${if (p.getAudioRoutingMode() == 1) "Session-based" else "System-wide"}")
        line("Pixel compat mode: ${p.getDpCompatMode()}  Frame: ${p.getDpFrameMs()} ms  Bands: ${p.getDpBandCount()}")
        line("Volume boost: ${p.getVolumeBoostPercent()}%  Limiter setting: ${p.getLimiterEnabled()}  Auto gain: ${p.getAutoGainEnabled()}  Preamp: ${p.getPreampGain()} dB")
        line("Engine: DP running=${EqService.isDpRunning}  boost dB=${DynamicsProcessingManager.volumeBoostDb}  compat=${DynamicsProcessingManager.compatMode}")
        line("Slider gains: ${runCatching { p.getSimpleEqGains()?.joinToString() }.getOrNull()}")
        line("Bluetooth battery: ${EqService.batteryReport}")
        line("Loudness: ${p.isLoudnessEnabled()}  lift dB=${com.bearinmind.equalizer314.state.EqPreferencesManager.loudnessExtraDb.joinToString()}  Comparing original: ${com.bearinmind.equalizer314.state.EqPreferencesManager.compareOriginal}  Quick Normal: ${com.bearinmind.equalizer314.state.EqPreferencesManager.quickNormal}")

        section("Easy mode sound")
        runCatching {
            val m = EasyStore(context).load()
            line("Device: ${m.currentDevice?.let { "${it.name} [${it.kind}]" } ?: "unknown"}  Remember per device: ${m.remember}")
            line("Preset: ${m.activePreset.name}  Draft: ${m.hasDraft}  Boost: ${m.activeBoost}%")
            line("Devices: " + m.devices.joinToString { "${it.name}→${m.preset(it.presetId).name}/${it.boost}%" })
        }.onFailure { line("(could not read: ${it.message})") }

        section("Per-app EQ")
        val effects = service?.sessionEffects
        if (effects == null) line("(service not connected)") else {
            line("Attached to: " + effects.getAttachedPackages().joinToString().ifEmpty { "nothing" })
            val started = effects.startedSessionsForReport()
            line("Started players (from dump): ${started?.sorted()?.joinToString() ?: "unknown"}")
            for (s in effects.getActiveSessions()) line("session ${s.sessionId} ${s.packageName} source=${s.source} playing=${s.isPlaying}" +
                " started=${started?.contains(s.sessionId) ?: "?"}")
        }

        section("Audio effects on each stream (media.audio_flinger)")
        val af = AudioPolicyDumpParser.dumpText("media.audio_flinger")
        if (af == null) line("(not readable: the one-time DUMP grant is needed)")
        else af.filter { EFFECT_LINES.containsMatchIn(it) }.takeLast(400).forEach { line(it.trimEnd()) }

        section("App log (latest)")
        runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "--pid=${Process.myPid()}", "-t", "3000"))
            val lines = proc.inputStream.bufferedReader().readLines()
            proc.waitFor()
            lines.filter { APP_TAGS.containsMatchIn(it) }.takeLast(250).forEach { line(it) }
        }.onFailure { line("(could not read the log: ${it.message})") }

        return if (sb.length > 150_000) sb.substring(sb.length - 150_000) else sb.toString()
    }
}
