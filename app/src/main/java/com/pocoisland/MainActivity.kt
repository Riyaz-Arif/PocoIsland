package com.pocoisland

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val PAGES = listOf("Setup", "Pill", "Expanded", "Colors", "Animation", "Features", "Apps")
private val SWATCHES = listOf(0xFF000000, 0xFF101018, 0xFF2B2B33, 0xFF0D1B3E, 0xFF2A0E3F, 0xFF06302B, 0xFF3B0A0A, 0xFFFFFFFF,
    0xFF4DD0FF, 0xFF7C6CFF, 0xFFFF5C8A, 0xFFFFC233, 0xFF43E06D, 0xFFFF7043).map { it.toInt() }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val config = Config(this)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF4DD0FF))) { App(config) } }
    }

    private fun go(intent: Intent) {
        try { startActivity(intent) } catch (e: Exception) {
            Toast.makeText(this, "Open this from phone Settings", Toast.LENGTH_LONG).show()
        }
    }
    private fun details(pkg: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

    @Composable
    private fun Glass(content: @Composable ColumnScope.() -> Unit) = Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x0DFFFFFF))))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp)).padding(16.dp), content = content)

    @Composable
    private fun App(config: Config) {
        var page by remember { mutableStateOf("Setup") }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12122A), Color(0xFF050508))))
            .systemBarsPadding()) {
            Text("PocoIsland", Modifier.padding(20.dp), Color.White, 28.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PAGES.forEach { p -> FilterChip(page == p, { page = p }, { Text(p) }) }
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ demo() }) { Text("Test notification") }
                OutlinedButton({ Bus.island?.show(Item("demo2", "Downloading", "update.zip", glyph = "↓", progress = 0.6f)) }) {
                    Text("Test progress") }
            }
            Crossfade(page, label = "page") { current -> Page(config, current) }
        }
    }

    private fun demo() {
        if (Bus.island == null) Toast.makeText(this, "Turn on the Accessibility service first", Toast.LENGTH_LONG).show()
        Bus.show(Item("demo", "PocoIsland", "Island is working. Tap the pill to open it.", glyph = "✉"))
    }

    @Composable
    private fun Page(config: Config, page: String) {
        var version by remember { mutableIntStateOf(0) }
        val apps = remember(page) {
            if (page != "Apps") emptyList() else packageManager
                .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
                .filter { it.first != packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }
        fun edit(block: android.content.SharedPreferences.Editor.() -> Unit) {
            config.prefs.edit().apply(block).apply(); version++
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (page == "Setup") item { Setup() }
            items(OPTIONS.filter { it.page == page }, key = { it.key }) { o ->
                Glass {
                    key(version) {
                        when (o) {
                            is Opt.Num -> {
                                var value by remember { mutableFloatStateOf(config.num(o.key).toFloat()) }
                                Text("${o.label}: ${value.roundToInt()}", color = Color.White)
                                Slider(value, { value = it; config.prefs.edit().putInt(o.key, it.roundToInt()).apply() },
                                    valueRange = o.min.toFloat()..o.max.toFloat())
                            }
                            is Opt.Flag -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(o.label, Modifier.weight(1f), Color.White)
                                Switch(config.flag(o.key), { on -> edit { putBoolean(o.key, on) } })
                            }
                            is Opt.Choice -> {
                                Text(o.label, color = Color.White)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    o.items.forEachIndexed { i, name ->
                                        FilterChip(config.num(o.key) == i, { edit { putInt(o.key, i) }; demo() }, { Text(name) })
                                    }
                                }
                            }
                            is Opt.Tint -> {
                                Text(o.label, color = Color.White)
                                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SWATCHES.forEach { c ->
                                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                                            .border(if (config.num(o.key) == c) 3.dp else 1.dp,
                                                if (config.num(o.key) == c) Color.Green else Color.Gray, CircleShape)
                                            .clickable { edit { putInt(o.key, c) } })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            items(apps, key = { it.first }) { (pkg, name) ->
                Glass {
                    var on by remember { mutableStateOf(config.appOn(pkg)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), Color.White)
                        TextButton({ go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)) }) {
                            Text("Popup off") }
                        Switch(on, { on = it; config.prefs.edit().putBoolean("app_$pkg", it).apply() })
                    }
                }
            }
        }
    }

    @Composable
    private fun Setup() {
        @Composable
        fun Step(title: String, help: String, action: () -> Unit) = Glass {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(help, color = Color.LightGray, fontSize = 13.sp)
            Button(action, Modifier.padding(top = 8.dp)) { Text("Open") }
        }
        Column {
            Step("1. Allow restricted settings", "For installed APKs: open App info, tap the ⋮ menu, choose Allow restricted settings. " +
                "If the menu is missing, try step 2 once and come back.") { go(details(packageName)) }
            Step("2. Accessibility service", "Turn on PocoIsland. It draws the pill over the status bar and reads no screen content.") {
                go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            Step("3. Notification access", "Needed for app notifications and music.") {
                go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            Step("4. Autostart (Xiaomi)", "Turn on PocoIsland so HyperOS does not stop it.") {
                go(Intent().setComponent(ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"))) }
            Step("5. Battery: no restrictions", "In App info, open Battery saver and choose No restrictions. " +
                "Also lock PocoIsland in the recent apps screen.") { go(details(packageName)) }
        }
    }
}
