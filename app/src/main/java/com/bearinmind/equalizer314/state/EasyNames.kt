package com.bearinmind.equalizer314.state

import android.content.Context
import com.bearinmind.equalizer314.R

/** Display names for Easy mode, shared by the Easy screen and the notification. */
object EasyNames {
    fun preset(context: Context, p: EasyModel.Preset): String =
        if (!p.builtIn) p.name else context.getString(when (p.id) {
            "b1" -> R.string.easy_preset_bass_boost; "b2" -> R.string.easy_preset_clear_vocals
            "b3" -> R.string.easy_preset_bright; "b4" -> R.string.easy_preset_podcast
            "b5" -> R.string.easy_preset_clear_bass
            else -> R.string.easy_preset_normal
        })
}
