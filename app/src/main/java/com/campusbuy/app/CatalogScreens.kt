package com.campusbuy.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

// ======================= INICIO (catálogo + búsqueda + filtros) =======================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun HomeScreen(nav: NavController) {
    var q by remember { mutableStateOf("") }
    var f by remember { mutableStateOf(Filters()) }
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var cats by remember { mutableStateOf<List<Category>>(emptyList()) }
    var sheet by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { cats = runCatching { Repo.categories() }.getOrDefault(emptyList()) }
    LaunchedEffect(q, f, tick) {
        delay(300)
        items = runCatching { Repo.catalog(q, f) }.getOrDefault(emptyList())
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("CampusBuy", actions = {
            IconButton({ tick++ }) { Icon(Icons.Default.Refresh, "Actualizar") }
            BadgedBox({ if (Local.cart.isNotEmpty()) Badge { Text("${Local.cart.size}") } }) {
                IconButton({ nav.navigate("cart") }) { Icon(Icons.Default.ShoppingCart, "Carrito") }
            }
        })
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Buscar artículos") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "Borrar") } })
            IconButton({ sheet = true }) { Icon(Icons.Default.FilterList, "Filtros") }
        }
        if (Repo.offline) Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Text("Sin conexión: mostrando datos guardados en el dispositivo", Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium)
        }
        val list = items
        when {
            list == null -> Loading()
            list.isEmpty() -> Empty("No hay artículos disponibles")
            else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list, key = { it.id }) { i ->
                    ItemCard(i, i.id in Local.favs, { Local.toggleFav(i.id) }) { nav.navigate("detail/${i.id}") }
                }
            }
        }
    }

    if (sheet) ModalBottomSheet({ sheet = false }) {
        var d by remember { mutableStateOf(f) }
        var min by remember { mutableStateOf(f.min?.toString() ?: "") }
        var max by remember { mutableStateOf(f.max?.toString() ?: "") }
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Filtros", style = MaterialTheme.typography.titleLarge)
            Text("Categoría", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cats.forEach { c -> FilterChip(d.cat == c.id, { d = d.copy(cat = if (d.cat == c.id) null else c.id) }, { Text(c.name) }) }
            }
            Text("Precio", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(min, { min = it }, Modifier.weight(1f), label = { Text("Mínimo") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(max, { max = it }, Modifier.weight(1f), label = { Text("Máximo") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Text("Estado del artículo", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CONDITIONS.forEach { c -> FilterChip(d.cond == c, { d = d.copy(cond = if (d.cond == c) null else c) }, { Text(c) }) }
            }
            Text("Ordenar por", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SORTS.forEachIndexed { i, s -> FilterChip(d.sort == i, { d = d.copy(sort = i) }, { Text(s) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ f = Filters(); sheet = false }, Modifier.weight(1f)) { Text("Quitar filtros") }
                Button({ f = d.copy(min = min.toDoubleOrNull(), max = max.toDoubleOrNull()); sheet = false }, Modifier.weight(1f)) { Text("Aplicar") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ======================= DETALLE =======================
@OptIn(ExperimentalFoundationApi::class)
@Composable fun DetailScreen(id: String, nav: NavController) {
    val ctx = LocalContext.current; val run = rememberRunner()
    var item by remember { mutableStateOf<Item?>(null) }
    var seller by remember { mutableStateOf<Profile?>(null) }
    var st by remember { mutableStateOf<SellerStats?>(null) }
    var reporting by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        run {
            val i = Repo.item(id); item = i
            seller = Repo.profile(i.sellerId); st = Repo.stats(i.sellerId)
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Detalle", { nav.popBackStack() }, actions = {
            IconButton({ reporting = true }) { Icon(Icons.Default.Flag, "Reportar") }
        })
        val i = item ?: return@Column Loading()
        val sold = i.status != "available"
        val own = i.sellerId == Repo.uid
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Box {
                val pager = rememberPagerState { i.photos.size.coerceAtLeast(1) }
                HorizontalPager(pager) { p ->
                    AsyncImage(i.photos.getOrNull(p), i.title, Modifier.fillMaxWidth().height(280.dp), contentScale = ContentScale.Crop)
                }
                IconButton({ Local.toggleFav(i.id) }, Modifier.align(Alignment.TopEnd)) {
                    Icon(if (i.id in Local.favs) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorito",
                        tint = androidx.compose.ui.graphics.Color(0xFFFF5252))
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sold) Text("Este artículo ya fue vendido", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Text(i.title, style = MaterialTheme.typography.headlineSmall)
                Text(money(i.price), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                AssistChip({}, { Text(i.condition) })
                Text(i.description)
                HorizontalDivider()
                Text("Vendedor: ${seller?.name ?: "..."}", fontWeight = FontWeight.Bold)
                st?.let { Row(verticalAlignment = Alignment.CenterVertically) { Stars(it.avg); Text("  ${it.avg} (${it.total})") } }
                    ?: Text("Sin calificaciones todavía")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({
                        if (Local.addCart(i.id)) ctx.toast("Agregado al carrito") else ctx.toast("Ya está en tu carrito")
                    }, Modifier.weight(1f), enabled = !sold && !own) {
                        Icon(Icons.Default.AddShoppingCart, null); Spacer(Modifier.width(6.dp)); Text("Carrito")
                    }
                    OutlinedButton({ nav.navigate("chat/${i.sellerId}") }, Modifier.weight(1f), enabled = !own) {
                        Icon(Icons.Default.Chat, null); Spacer(Modifier.width(6.dp)); Text("Contactar")
                    }
                }
                if (own) Text("Es tu publicación.", color = MaterialTheme.colorScheme.outline)
            }
        }
        if (reporting) {
            val reasons = listOf("Contenido inapropiado", "Posible fraude", "Artículo prohibido", "Otro")
            var sel by remember { mutableStateOf<String?>(null) }
            AlertDialog({ reporting = false }, title = { Text("Reportar publicación") }, text = {
                Column { reasons.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(sel == r, { sel = r }); Text(r) }
                } }
            }, confirmButton = {
                TextButton({
                    run { Repo.report(i.id, sel!!); ctx.toast("Reporte enviado. ¡Gracias!"); reporting = false }
                }, enabled = sel != null) { Text("Enviar") }
            }, dismissButton = { TextButton({ reporting = false }) { Text("Cancelar") } })
        }
    }
}

// ======================= FAVORITOS =======================
@Composable fun FavoritesScreen(nav: NavController) {
    val ids = Local.favs
    var items by remember { mutableStateOf<List<Item>?>(null) }
    LaunchedEffect(ids) { items = runCatching { Repo.itemsByIds(ids.toList()) }.getOrDefault(emptyList()) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Favoritos")
        val list = items
        when {
            list == null -> Loading()
            list.isEmpty() -> Empty("Aún no tienes favoritos")
            else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list, key = { it.id }) { i ->
                    ItemCard(i, true, { Local.toggleFav(i.id) }, unavailable = i.status != "available") { nav.navigate("detail/${i.id}") }
                }
            }
        }
    }
}

// ======================= CARRITO =======================
@Composable fun CartScreen(nav: NavController) {
    val ctx = LocalContext.current; val run = rememberRunner()
    val ids = Local.cart
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(ids) { items = runCatching { Repo.itemsByIds(ids.toList()) }.getOrDefault(emptyList()) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Carrito", { nav.popBackStack() })
        val list = items
        when {
            list == null -> Loading()
            list.isEmpty() -> Empty("Tu carrito está vacío")
            else -> {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.id }) { i ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(i.photos.firstOrNull(), null, Modifier.size(72.dp), contentScale = ContentScale.Crop)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(i.title, maxLines = 1, fontWeight = FontWeight.Bold); Text(money(i.price))
                                }
                                IconButton({ Local.removeCart(i.id) }) { Icon(Icons.Default.Delete, "Quitar") }
                            }
                        }
                    }
                }
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.padding(16.dp).fillMaxWidth()) {
                        Text("Total: ${money(list.sumOf { it.price })}", style = MaterialTheme.typography.titleLarge)
                        Button({ confirm = true }, Modifier.fillMaxWidth()) { Text("Confirmar pedido") }
                    }
                }
            }
        }
    }
    if (confirm) AlertDialog({ confirm = false }, title = { Text("Confirmar pedido") },
        text = { Text("Se enviará una solicitud de compra a cada vendedor.") },
        confirmButton = {
            TextButton({
                confirm = false
                run {
                    val failed = mutableListOf<String>()
                    items.orEmpty().forEach { i ->
                        try { Repo.confirmOrder(i.id) } catch (e: Exception) { failed += i.title }
                    }
                    Local.clearCart()
                    ctx.toast(if (failed.isEmpty()) "Pedido enviado" else "No disponibles (retirados): ${failed.joinToString()}")
                    if (failed.size < items.orEmpty().size) nav.navigate("orders/buy")
                }
            }) { Text("Confirmar") }
        }, dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
}
