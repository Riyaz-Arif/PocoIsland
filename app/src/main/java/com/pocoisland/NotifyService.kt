package com.pocoisland

import android.app.Notification
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

fun Drawable.toIcon(size: Int = 128): Bitmap {
    val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, size, size); draw(Canvas(b)); return b
}

class NotifyService : NotificationListenerService() {
    private var controller: MediaController? = null
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() { pick(emptyList()) }
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it ?: emptyList()) }

    override fun onListenerConnected() {
        val manager = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, NotifyService::class.java)
        manager.addOnActiveSessionsChangedListener(sessions, me)
        pick(manager.getActiveSessions(me))
    }

    override fun onListenerDisconnected() {
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessions)
        pick(emptyList())
    }

    private fun pick(list: List<MediaController>) {
        controller?.unregisterCallback(callback)
        controller = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        controller?.registerCallback(callback)
        publish()
    }

    private fun publish() {
        val c = controller
        val data = c?.metadata
        if (c == null || data == null || !Config(this).flag("music")) { Bus.media = null; return }
        val state = c.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val since = if (playing) SystemClock.elapsedRealtime() - state!!.lastPositionUpdateTime else 0L
        Bus.media = Media(
            data.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Playing",
            data.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "",
            data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: data.getBitmap(MediaMetadata.METADATA_KEY_ART),
            playing, (state?.position ?: 0L) + since, data.getLong(MediaMetadata.METADATA_KEY_DURATION), c.packageName,
            { if (playing) c.transportControls.pause() else c.transportControls.play() },
            { c.transportControls.skipToNext() }, { c.transportControls.skipToPrevious() })
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val config = Config(this)
        val n = sbn.notification
        if (sbn.packageName == packageName || !config.appOn(sbn.packageName)) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        val progress = if (max > 0) extras.getInt(Notification.EXTRA_PROGRESS).toFloat() / max else null
        if (progress != null && !config.flag("progress")) return
        val call = n.category == Notification.CATEGORY_CALL
        if (sbn.isOngoing && progress == null && !call) return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = if (config.flag("private")) "New notification"
                   else extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val icon = runCatching { packageManager.getApplicationIcon(sbn.packageName).toIcon() }.getOrNull()
        val actions = (n.actions ?: emptyArray()).filter { it.remoteInputs == null && it.title != null }.take(3)
            .map { a -> Action(a.title.toString()) { runCatching { a.actionIntent.send() } } }
        Bus.show(Item(sbn.key, title, text, icon, color = n.color, pkg = sbn.packageName,
            open = n.contentIntent, actions = actions, progress = progress))
        // Only clear what the island really showed.
        if (config.flag("clear") && Bus.island?.visible == true && !sbn.isOngoing && !call && sbn.isClearable)
            cancelNotification(sbn.key)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // If we cleared it ourselves, keep showing it on the island.
        if (!Config(this).flag("clear")) Bus.remove(sbn.key)
    }
}
