package com.campusbuy.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Notifier {
    private const val CH = "campusbuy"
    fun init(c: Context) {
        if (Build.VERSION.SDK_INT >= 26)
            c.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CH, "CampusBuy", NotificationManager.IMPORTANCE_DEFAULT))
    }
    fun show(c: Context, title: String, text: String, route: String) {
        val i = Intent(c, MainActivity::class.java).apply {
            putExtra("route", route); flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(c, route.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CH).setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(c).notify(System.nanoTime().toInt(), n) } catch (_: SecurityException) {}
    }

    /** Escucha en tiempo real mensajes, artículos nuevos y solicitudes de compra. */
    suspend fun listen(c: Context) {
        val me = Repo.uid ?: return
        val ch = supabase.channel("global-$me")
        val msgs = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = "messages" }
        val items = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = "items" }
        val orders = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = "orders" }
        ch.subscribe()
        try {
            coroutineScope {
                launch { msgs.collect {
                    val m = it.decodeRecord<Message>()
                    if (m.receiverId == me) show(c, "Nuevo mensaje", m.content, "chats")
                } }
                launch { items.collect {
                    val i = it.decodeRecord<Item>()
                    if (i.sellerId != me) show(c, "Nuevo artículo", i.title, "home")
                } }
                launch { orders.collect {
                    val o = it.decodeRecord<OrderRow>()
                    if (o.sellerId == me) show(c, "Nueva solicitud de compra", o.itemTitle, "orders/sell")
                } }
            }
        } finally {
            withContext(NonCancellable) { ch.unsubscribe(); supabase.realtime.removeChannel(ch) }
        }
    }
}
