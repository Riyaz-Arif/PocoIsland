package com.pocoisland

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.service.notification.NotificationListenerService
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/** An accessibility service is used only so the pill can sit on top of the status bar. */
class IslandService : AccessibilityService() {
    private var view: IslandView? = null
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var windows: WindowManager
    private lateinit var config: Config

    private val settings = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        params.x = dp(config.num("x")); params.y = dp(config.num("y")) - dp(10)
        view?.refresh(); update(); applyVisibility()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> if (config.flag("charging"))
                    Bus.show(Item("power", "Charging $level%", "Charger connected", glyph = "⚡", color = 0xFF43E06D.toInt(), progress = level / 100f))
                Intent.ACTION_BATTERY_LOW -> if (config.flag("charging"))
                    Bus.show(Item("power", "Battery low $level%", "Connect a charger", glyph = "!", color = 0xFFFF5252.toInt()))
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (config.flag("ringer") && !isInitialStickyBroadcast) {
                    val name = when (intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, 2)) { 0 -> "Silent"; 1 -> "Vibrate"; else -> "Ring" }
                    Bus.show(Item("ringer", "$name mode", "Sound mode changed", glyph = "♪"))
                }
                Intent.ACTION_USER_PRESENT -> if (config.flag("unlock"))
                    Bus.show(Item("unlock", "Welcome back", "Battery $level%", glyph = "✓"))
            }
        }
    }

    private val devices = object : AudioDeviceCallback() {
        private var first = true
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (first) { first = false; return } // the first call only lists what is already there
            if (!config.flag("audio")) return
            val kinds = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
            added.firstOrNull { it.isSink && it.type in kinds }?.let {
                Bus.show(Item("audio", "Headphones connected", it.productName.toString(), glyph = "♫"))
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onServiceConnected() {
        config = Config(this)
        windows = getSystemService(WindowManager::class.java)
        params = WindowManager.LayoutParams(
            dp(config.num("pillW") + 30), dp(config.num("pillH") + 30),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.x = dp(config.num("x")); params.y = dp(config.num("y")) - dp(10)
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        val island = IslandView(this) { width, height, expanded ->
            params.width = width; params.height = height
            val blur = expanded && config.flag("blur") && windows.isCrossWindowBlurEnabled
            if (blur) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = config.num("blurAmount")
            } else params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            update()
        }
        view = island
        windows.addView(island, params)
        Bus.island = island
        island.refresh()
        applyVisibility()
        config.prefs.registerOnSharedPreferenceChangeListener(settings)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_BATTERY_LOW)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION); addAction(Intent.ACTION_USER_PRESENT)
        })
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(devices, null)
        NotificationListenerService.requestRebind(ComponentName(this, NotifyService::class.java))
    }

    private fun update() { view?.let { if (it.isAttachedToWindow) windows.updateViewLayout(it, params) } }

    private fun applyVisibility() {
        val hide = config.flag("landscape") && resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        view?.visible = !hide
        view?.visibility = if (hide) View.GONE else View.VISIBLE
    }

    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); applyVisibility() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        view?.let {
            config.prefs.unregisterOnSharedPreferenceChangeListener(settings)
            unregisterReceiver(receiver)
            getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(devices)
            it.destroy(); windows.removeView(it)
        }
        view = null; Bus.island = null
        return super.onUnbind(intent)
    }
}
