package com.campusbuy.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

// ======================= LISTA DE CONVERSACIONES =======================
@Composable fun ChatsScreen(nav: NavController) {
    var convs by remember { mutableStateOf<List<Triple<String, String, Message>>?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val me = Repo.uid!!
            val last = Repo.allMessages().groupBy { if (it.senderId == me) it.receiverId else it.senderId }
                .mapValues { it.value.first() }                       // ya vienen del más reciente al más antiguo
            val names = Repo.profiles(last.keys.toList()).associate { it.id to it.name }
            convs = last.map { (id, m) -> Triple(id, names[id] ?: "Usuario", m) }.sortedByDescending { it.third.createdAt }
        }.onFailure { convs = emptyList() }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Mensajes")
        val l = convs
        when {
            l == null -> Loading()
            l.isEmpty() -> Empty("No tienes conversaciones.\nContacta a un vendedor desde el detalle de un artículo.")
            else -> LazyColumn {
                items(l, key = { it.first }) { (id, name, m) ->
                    ListItem(headlineContent = { Text(name, fontWeight = FontWeight.Bold) },
                        supportingContent = { Text(m.content, maxLines = 1) },
                        trailingContent = { Text(fmtDate(m.createdAt, "HH:mm")) },
                        modifier = Modifier.clickable { nav.navigate("chat/$id") })
                    HorizontalDivider()
                }
            }
        }
    }
}

// ======================= CHAT INDIVIDUAL (tiempo real) =======================
@Composable fun ChatScreen(other: String, nav: NavController) {
    val run = rememberRunner(); val me = Repo.uid
    var name by remember { mutableStateOf("Chat") }
    var msgs by remember { mutableStateOf<List<Message>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    val ls = rememberLazyListState()

    LaunchedEffect(other) {
        runCatching { name = Repo.profile(other).name; msgs = Repo.chat(other) }
        val ch = supabase.channel("chat-$other-${System.nanoTime()}")
        val flow = ch.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = "messages" }
        ch.subscribe()
        try {
            flow.collect {
                val m = it.decodeRecord<Message>()
                val mine = (m.senderId == me && m.receiverId == other) || (m.senderId == other && m.receiverId == me)
                if (mine && msgs.none { x -> x.id == m.id }) msgs = msgs + m
            }
        } finally { withContext(NonCancellable) { ch.unsubscribe(); supabase.realtime.removeChannel(ch) } }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) ls.animateScrollToItem(msgs.lastIndex) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(name, { nav.popBackStack() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = ls, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(msgs, key = { it.id }) { m ->
                val mineMsg = m.senderId == me
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mineMsg) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(shape = RoundedCornerShape(14.dp), color = if (mineMsg) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(10.dp)) {
                            Text(m.content)
                            Text(fmtDate(m.createdAt, "HH:mm"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Escribe un mensaje") }, maxLines = 4)
            IconButton({
                val t = text.trim(); if (t.isEmpty()) return@IconButton      // no envía mensajes vacíos
                text = ""; run { Repo.send(other, t) }
            }) { Icon(Icons.Default.Send, "Enviar") }
        }
    }
}

// ======================= COMPRAS / VENTAS =======================
@Composable fun OrdersScreen(kind: String, nav: NavController) {
    val buy = kind == "buy"; val run = rememberRunner()
    var orders by remember { mutableStateOf<List<OrderRow>?>(null) }
    var rated by remember { mutableStateOf(setOf<String>()) }
    var tick by remember { mutableIntStateOf(0) }
    var rating by remember { mutableStateOf<OrderRow?>(null) }
    LaunchedEffect(tick) {
        runCatching { orders = if (buy) Repo.purchases() else Repo.sales(); if (buy) rated = Repo.ratedOrderIds() }
            .onFailure { orders = emptyList() }
    }
    val label = mapOf("pending" to "Pendiente", "delivered" to "Entregado", "cancelled" to "Cancelado")

    Column(Modifier.fillMaxSize()) {
        TopBar(if (buy) "Mis compras" else "Mis ventas", { nav.popBackStack() })
        val l = orders
        when {
            l == null -> Loading()
            l.isEmpty() -> Empty(if (buy) "Aún no tienes compras" else "Aún no tienes ventas")
            else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(l, key = { it.id }) { o ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(o.itemPhoto, null, Modifier.size(72.dp), contentScale = ContentScale.Crop)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(o.itemTitle, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text("${money(o.price)} · ${if (buy) "Vendedor: ${o.seller?.name}" else "Comprador: ${o.buyer?.name}"}")
                                Text("${fmtDate(o.createdAt)} · ${label[o.status]}", color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            TextButton({ nav.navigate("chat/${if (buy) o.sellerId else o.buyerId}") }) { Text("Chatear") }
                            if (!buy && o.status == "pending") {
                                TextButton({ run { Repo.setOrderStatus(o.id, "delivered"); tick++ } }) { Text("Entregado") }
                                TextButton({ run { Repo.setOrderStatus(o.id, "cancelled"); tick++ } }) { Text("Cancelar", color = MaterialTheme.colorScheme.error) }
                            }
                            if (buy && o.status == "delivered" && o.id !in rated) TextButton({ rating = o }) { Text("Calificar") }
                            if (buy && o.id in rated) Text("Calificado", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
    }
    rating?.let { o ->
        var stars by remember { mutableIntStateOf(0) }
        AlertDialog({ rating = null }, title = { Text("Calificar a ${o.seller?.name}") }, text = {
            Row { (1..5).forEach { n ->
                IconButton({ stars = n }) { Icon(if (n <= stars) Icons.Default.Star else Icons.Default.StarBorder, "$n", tint = Color(0xFFFFB300)) }
            } }
        }, confirmButton = {
            TextButton({ run { Repo.rate(o, stars); rating = null; tick++ } }, enabled = stars > 0) { Text("Enviar") }
        }, dismissButton = { TextButton({ rating = null }) { Text("Cancelar") } })
    }
}

// ======================= PERFIL =======================
@Composable fun ProfileScreen(nav: NavController) {
    val run = rememberRunner()
    var me by remember { mutableStateOf<Profile?>(null) }
    var st by remember { mutableStateOf<SellerStats?>(null) }
    var ratings by remember { mutableStateOf<List<Rating>>(emptyList()) }
    LaunchedEffect(Unit) { runCatching { val id = Repo.uid!!; me = Repo.profile(id); st = Repo.stats(id); ratings = Repo.ratings(id) } }

    Column(Modifier.fillMaxSize()) {
        TopBar("Perfil")
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Column {
                Text(me?.name ?: "", style = MaterialTheme.typography.headlineSmall)
                Text(me?.email ?: "", color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(8.dp))
                val s = st
                if (s == null) Text("Aún no tienes calificaciones")
                else Row(verticalAlignment = Alignment.CenterVertically) { Stars(s.avg, 24); Text("  ${s.avg} (${s.total} calificaciones)") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ nav.navigate("orders/buy") }, Modifier.fillMaxWidth()) { Text("Mis compras") }
                OutlinedButton({ nav.navigate("orders/sell") }, Modifier.fillMaxWidth()) { Text("Mis ventas") }
                Button({ run { Repo.signOut() } }, Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Cerrar sesión") }
                if (ratings.isNotEmpty()) Text("Calificaciones recibidas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            } }
            items(ratings) { r ->
                ListItem(headlineContent = { Text(r.buyer?.name ?: "Estudiante") }, supportingContent = { Text(fmtDate(r.createdAt)) },
                    trailingContent = { Stars(r.stars.toDouble(), 16) })
            }
        }
    }
}
