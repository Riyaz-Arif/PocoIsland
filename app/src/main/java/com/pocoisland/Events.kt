package com.pocoisland

import android.app.PendingIntent
import android.graphics.Bitmap

class Action(val label: String, val run: () -> Unit)

/** Anything the island can show. */
class Item(
    val key: String, val title: String, val text: String,
    val icon: Bitmap? = null, val glyph: String = "●", val color: Int = 0,
    val pkg: String? = null, val open: PendingIntent? = null,
    val actions: List<Action> = emptyList(), val progress: Float? = null,
)

class Media(val title: String, val artist: String, val art: Bitmap?, val playing: Boolean,
            val position: Long, val duration: Long, val pkg: String,
            val toggle: () -> Unit, val next: () -> Unit, val previous: () -> Unit)

/** Both services live in the same process, so they talk through this. */
object Bus {
    var island: IslandView? = null
    var media: Media? = null
        set(v) { field = v; island?.refresh() }
    fun show(item: Item) { island?.show(item) }
    fun remove(key: String) { island?.remove(key) }
}
