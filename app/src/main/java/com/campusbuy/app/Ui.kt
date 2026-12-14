package com.campusbuy.app

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun Context.toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
fun money(d: Double) = "$" + "%,.2f".format(d)
fun fmtDate(s: String?, p: String = "dd/MM/yyyy"): String = try {
    OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(p))
} catch (e: Exception) { s?.take(10) ?: "" }

/** Ejecuta una acción suspendida y muestra el error como mensaje en pantalla. */
@Composable fun rememberRunner(): ((suspend () -> Unit) -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    return { block ->
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { ctx.toast(e.message?.lineSequence()?.firstOrNull() ?: "Ocurrió un error") }
        }
    }
}

@Composable fun Loading() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
@Composable fun Empty(msg: String) = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
    Text(msg, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.outline)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(title = { Text(title) }, actions = actions, navigationIcon = {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
    })
}

@Composable fun Stars(value: Double, size: Int = 18) = Row {
    repeat(5) { i ->
        Icon(if (i < Math.round(value)) Icons.Default.Star else Icons.Default.StarBorder, null,
            tint = Color(0xFFFFB300), modifier = Modifier.size(size.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ItemCard(item: Item, fav: Boolean = false, onFav: (() -> Unit)? = null,
                         unavailable: Boolean = false, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Box {
            AsyncImage(item.photos.firstOrNull(), item.title, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(180.dp))
            if (onFav != null) IconButton(onFav, Modifier.align(Alignment.TopEnd).padding(6.dp)
                .background(Color(0x66000000), CircleShape)) {
                Icon(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorito",
                    tint = if (fav) Color(0xFFFF5252) else Color.White)
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(money(item.price), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            if (unavailable) Text("No disponible", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable fun Picker(label: String, options: List<String>, selected: String?, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(selected ?: label) }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o) }, { onSelect(i); open = false }) }
        }
    }
}
