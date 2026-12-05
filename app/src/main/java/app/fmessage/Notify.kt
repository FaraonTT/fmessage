package app.fmessage

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Что сейчас видит пользователь: чтобы не уведомлять об открытом чате */
object AppState {
    @Volatile var visible = false
    @Volatile var openPeer: String? = null
}

/** Чат, который нужно открыть после нажатия на уведомление */
object NavRequest {
    var peer by mutableStateOf<String?>(null)
}

object Notifier {
    const val SERVICE_CHANNEL = "service"
    const val SERVICE_ID = 1
    private val lines = HashMap<String, MutableList<String>>()

    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)

    // звук и вибрацию канала после создания изменить нельзя, поэтому на каждое сочетание свой канал
    private fun messageChannel() = "msg_" + (if (Prefs.sound) "1" else "0") + (if (Prefs.vibrate) "1" else "0")

    fun ensureChannels(c: Context) {
        val m = manager(c)
        val id = messageChannel()
        m.notificationChannels.filter { it.id.startsWith("msg_") && it.id != id }.forEach { m.deleteNotificationChannel(it.id) }
        val ch = NotificationChannel(id, "Сообщения", NotificationManager.IMPORTANCE_HIGH)
        if (!Prefs.sound) ch.setSound(null, null)
        ch.enableVibration(Prefs.vibrate)
        m.createNotificationChannel(ch)
        m.createNotificationChannel(NotificationChannel(SERVICE_CHANNEL, "Фоновая проверка сообщений", NotificationManager.IMPORTANCE_LOW))
    }

    fun allowed(c: Context): Boolean = manager(c).areNotificationsEnabled()

    private fun openIntent(c: Context, peer: String?): PendingIntent {
        val i = Intent(c, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (peer != null) i.putExtra("peer", peer).setData(Uri.parse("fmessage://chat/$peer"))
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun action(c: Context, peer: String, kind: String): PendingIntent {
        val i = Intent(c, ActionReceiver::class.java).setAction(kind).putExtra("peer", peer)
            .setData(Uri.parse("fmessage://$kind/$peer"))
        // для поля ответа система должна дописать текст в intent, поэтому он изменяемый
        val mutable = if (kind == "reply" && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE
        else if (kind == "reply") 0 else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    fun service(c: Context): Notification = Notification.Builder(c, SERVICE_CHANNEL)
        .setSmallIcon(R.drawable.ic_notify)
        .setContentTitle("fMessage")
        .setContentText("Проверяет новые сообщения")
        .setContentIntent(openIntent(c, null))
        .setOngoing(true)
        .build()

    /** peer == null — служебное уведомление без действий */
    fun show(c: Context, peer: String?, title: String, text: String) {
        ensureChannels(c)
        val key = peer ?: "info"
        val all = synchronized(lines) {
            val l = lines.getOrPut(key) { mutableListOf() }
            l.add(text)
            while (l.size > 6) l.removeAt(0)
            l.toList()
        }
        val shown = if (Prefs.preview || peer == null) text else "Новое сообщение"
        val style = Notification.BigTextStyle()
            .bigText(if (Prefs.preview || peer == null) all.joinToString("\n") else shown)
        val b = Notification.Builder(c, messageChannel())
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(shown)
            .setStyle(style)
            .setContentIntent(openIntent(c, peer))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        if (peer != null) {
            val send = Icon.createWithResource(c, R.drawable.ic_notify)
            val input = RemoteInput.Builder("reply").setLabel("Ответ").build()
            b.addAction(Notification.Action.Builder(send, "Ответить", action(c, peer, "reply")).addRemoteInput(input).build())
            b.addAction(Notification.Action.Builder(send, "Прочитано", action(c, peer, "read")).build())
        }
        manager(c).notify(key, 2, b.build())
    }

    fun cancel(c: Context, peer: String) {
        synchronized(lines) { lines.remove(peer) }
        manager(c).cancel(peer, 2)
    }

    fun cancelAll(c: Context) {
        synchronized(lines) { lines.clear() }
        manager(c).cancelAll()
    }
}

/** Фоновая служба: опрашивает новые входящие и показывает уведомления */
class NotifyService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Api.init(this)
        Prefs.init(this)
        Notifier.ensureChannels(this)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(Notifier.SERVICE_ID, Notifier.service(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(Notifier.SERVICE_ID, Notifier.service(this))
        }.isSuccess
        if (!started || Api.token.isEmpty() || !Prefs.notify) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive != true) job = scope.launch {
            var n = 0
            while (isActive && Api.token.isNotEmpty() && Prefs.notify) {
                runCatching { check() }
                if (n++ % 6 == 5 && runCatching { Api.revoked() }.getOrDefault(false)) {
                    Api.logout()
                    Notifier.show(this@NotifyService, null, "fMessage", "Сеанс на этом устройстве завершён")
                }
                delay(Prefs.interval * 1000L)
            }
            stopSelf()
        }
        return START_STICKY
    }

    private suspend fun check() {
        val me = Api.uid
        val last = Prefs.lastSeen(me)
        if (last < 0) {
            Api.lastIncomingId()?.let { Prefs.setLastSeen(me, it) }
            return
        }
        val list = Api.incoming(last) ?: return
        if (me != Api.uid) return
        list.forEach { m ->
            val open = AppState.visible && AppState.openPeer == m.from
            if (m.readAt == null && m.from !in Prefs.muted && !open) {
                if (m.from !in Api.nicks) Api.loadPeer(m.from)
                val text = when {
                    m.gift != null -> "🎁 Вам подарок" + if (m.body.isEmpty()) "" else ": " + m.body
                    m.image != null && m.body.isEmpty() -> "📷 Фото"
                    else -> m.body
                }
                Notifier.show(this, m.from, Api.nicks[m.from] ?: "fMessage", text)
            }
        }
        list.lastOrNull()?.let { Prefs.setLastSeen(me, it.id) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Запускает или останавливает службу согласно входу и настройкам */
        fun sync(c: Context) {
            Prefs.init(c)
            val i = Intent(c, NotifyService::class.java)
            if (Api.token.isNotEmpty() && Prefs.notify) runCatching { c.startForegroundService(i) }
            else c.stopService(i)
        }
    }
}

/** Кнопки «Ответить» и «Прочитано» в уведомлении */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Api.init(context)
        Prefs.init(context)
        val peer = intent.getStringExtra("peer") ?: return
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("reply")?.toString()?.trim()
        val kind = intent.action
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (kind == "reply" && !reply.isNullOrEmpty() && !Api.send(peer, reply.take(4000))) {
                    Notifier.show(app, peer, Api.nicks[peer] ?: "fMessage", "Ответ не отправлен")
                } else {
                    Api.markRead(peer)
                    Notifier.cancel(app, peer)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Возвращает службу после перезагрузки телефона и обновления приложения */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Api.init(context)
        NotifyService.sync(context)
    }
}
