package com.pocoisland

import android.content.Context
import android.content.SharedPreferences

/** One customisable setting. The settings screens are generated from this list. */
sealed class Opt(val page: String, val key: String, val label: String) {
    class Num(page: String, key: String, label: String, val def: Int, val min: Int, val max: Int) : Opt(page, key, label)
    class Flag(page: String, key: String, label: String, val def: Boolean) : Opt(page, key, label)
    class Choice(page: String, key: String, label: String, val items: List<String>, val def: Int = 0) : Opt(page, key, label)
    class Tint(page: String, key: String, label: String, val def: Int) : Opt(page, key, label)
}

val IDLE_ANIMS = listOf("None", "Glow", "Breathe", "Equalizer", "Orbit", "Wave", "Rainbow", "Comet", "Dots")
val OPEN_ANIMS = listOf("Spring", "Bouncy", "Liquid", "Smooth", "Jelly", "Fade zoom", "Drop", "Snappy")

val OPTIONS: List<Opt> = listOf(
    Opt.Num("Pill", "pillW", "Width", 96, 40, 200),
    Opt.Num("Pill", "pillH", "Height", 30, 18, 56),
    Opt.Num("Pill", "x", "Left / right", 0, -160, 160),
    Opt.Num("Pill", "y", "Top distance", 6, 0, 60),
    Opt.Num("Pill", "radius", "Corner roundness", 28, 0, 28),
    Opt.Num("Pill", "compactW", "Width with notification", 230, 140, 340),
    Opt.Num("Pill", "opacity", "Opacity %", 100, 30, 100),
    Opt.Num("Pill", "border", "Border thickness", 0, 0, 4),
    Opt.Flag("Pill", "shadow", "Soft shadow", true),

    Opt.Num("Expanded", "expW", "Width", 350, 240, 390),
    Opt.Num("Expanded", "expH", "Height", 156, 120, 240),
    Opt.Num("Expanded", "expRadius", "Corner roundness", 36, 0, 60),
    Opt.Num("Expanded", "expOpacity", "Opacity %", 86, 30, 100),
    Opt.Num("Expanded", "pad", "Inner spacing", 16, 8, 28),
    Opt.Num("Expanded", "titleSize", "Title size", 16, 12, 22),
    Opt.Num("Expanded", "textSize", "Text size", 13, 10, 18),
    Opt.Num("Expanded", "iconSize", "Icon size", 44, 28, 64),
    Opt.Flag("Expanded", "blur", "Blur behind (if phone supports)", true),
    Opt.Num("Expanded", "blurAmount", "Blur strength", 40, 5, 100),
    Opt.Flag("Expanded", "gloss", "Liquid glass shine", true),
    Opt.Flag("Expanded", "actions", "Notification action buttons", true),

    Opt.Tint("Colors", "bg", "Pill background", 0xFF000000.toInt()),
    Opt.Tint("Colors", "expBg", "Expanded background", 0xFF101018.toInt()),
    Opt.Tint("Colors", "fg", "Text", 0xFFFFFFFF.toInt()),
    Opt.Tint("Colors", "accent", "Accent", 0xFF4DD0FF.toInt()),
    Opt.Tint("Colors", "borderColor", "Border", 0xFF4DD0FF.toInt()),
    Opt.Flag("Colors", "appColor", "Use each app's own color", true),

    Opt.Choice("Animation", "idle", "Idle pill animation", IDLE_ANIMS, 1),
    Opt.Choice("Animation", "notifyAnim", "Notification pill animation", IDLE_ANIMS, 3),
    Opt.Choice("Animation", "open", "Open / close style", OPEN_ANIMS, 2),
    Opt.Choice("Animation", "content", "Content animation", listOf("Fade", "Slide up", "Slide side", "Zoom", "Pop", "Typewriter"), 1),
    Opt.Num("Animation", "speed", "Speed %", 100, 40, 200),

    Opt.Flag("Features", "music", "Music player and equalizer", true),
    Opt.Flag("Features", "charging", "Charging and low battery", true),
    Opt.Flag("Features", "ringer", "Silent / vibrate change", true),
    Opt.Flag("Features", "audio", "Headphones connected", true),
    Opt.Flag("Features", "unlock", "Unlock greeting", false),
    Opt.Flag("Features", "progress", "Download / upload progress", true),
    Opt.Flag("Features", "tools", "Torch and timer when idle", true),
    Opt.Flag("Features", "haptic", "Vibration on touch", true),
    Opt.Flag("Features", "landscape", "Hide in landscape", true),
    Opt.Flag("Features", "autoExpand", "Open card automatically", false),
    Opt.Num("Features", "timeout", "Notification stays (seconds)", 5, 2, 20),

    Opt.Flag("Apps", "clear", "Remove system notification after showing it here", false),
    Opt.Flag("Apps", "private", "Hide message text", false),
)

class Config(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("island", Context.MODE_PRIVATE)
    fun num(key: String) = prefs.getInt(key, when (val o = OPTIONS.first { it.key == key }) {
        is Opt.Num -> o.def; is Opt.Choice -> o.def; is Opt.Tint -> o.def; is Opt.Flag -> 0 })
    fun flag(key: String) = prefs.getBoolean(key, (OPTIONS.first { it.key == key } as Opt.Flag).def)
    fun appOn(pkg: String) = prefs.getBoolean("app_$pkg", true)
}
