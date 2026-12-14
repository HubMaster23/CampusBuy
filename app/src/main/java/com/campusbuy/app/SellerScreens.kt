package com.campusbuy.app

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import coil.compose.AsyncImage
import java.io.ByteArrayOutputStream
import java.io.File

/** Reduce y comprime la foto antes de subirla (máx. ~1600 px, JPEG 80%). */
fun compress(ctx: Context, uri: Uri): ByteArray {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
    var s = 1; while (opts.outWidth / s > 1600) s *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
    }!!
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}

// ======================= PUBLICAR =======================
@Composable fun PublishScreen(nav: NavController) {
    val ctx = LocalContext.current; val run = rememberRunner()
    // rememberSaveable: el formulario sobrevive si Android recrea la Activity al volver de la cámara
    var title by rememberSaveable { mutableStateOf("") }; var desc by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var cats by remember { mutableStateOf<List<Category>>(emptyList()) }
    var catId by rememberSaveable { mutableStateOf<String?>(null) }
    val cat: Category? = cats.firstOrNull { it.id.toString() == catId }
    var cond by rememberSaveable { mutableStateOf<String?>(null) }
    val photos: SnapshotStateList<Uri> = rememberSaveable(saver = listSaver<SnapshotStateList<Uri>, String>(
        save = { l -> l.map { it.toString() } },
        restore = { l -> l.map { Uri.parse(it) }.toMutableStateList() }
    )) { mutableStateListOf() }
    var error by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    var camUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    LaunchedEffect(Unit) { run { cats = Repo.categories() } }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { photos.addAll(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) camUri?.let { photos.add(it) } }
    val launchCamera = {
        val f = File(ctx.cacheDir, "photo_${System.currentTimeMillis()}.jpg")
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f); camUri = u; camera.launch(u)
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else ctx.toast("Se necesita el permiso de cámara para tomar fotos")
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Publicar artículo", { nav.popBackStack() })
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Título") }, singleLine = true)
            OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth(), label = { Text("Descripción") }, minLines = 3)
            Picker("Categoría", cats.map { it.name }, cat?.name) { catId = cats[it].id.toString() }
            Picker("Estado del artículo", CONDITIONS, cond) { cond = CONDITIONS[it] }
            OutlinedTextField(price, { price = it }, Modifier.fillMaxWidth(), label = { Text("Precio") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text("Fotos (${photos.size})")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ camPerm.launch(Manifest.permission.CAMERA) }) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Cámara") }
                OutlinedButton({ gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Galería") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos.toList()) { u ->
                    Box { AsyncImage(u, null, Modifier.size(96.dp), contentScale = ContentScale.Crop)
                        IconButton({ photos.remove(u) }, Modifier.align(Alignment.TopEnd).size(28.dp)) { Icon(Icons.Default.Cancel, "Quitar") } }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({
                val p = price.toDoubleOrNull()
                error = when {
                    title.isBlank() || desc.isBlank() || cat == null || cond == null || price.isBlank() || photos.isEmpty() ->
                        "Todos los campos y al menos una foto son obligatorios"
                    p == null || p <= 0 -> "El precio debe ser un número mayor a cero"
                    else -> null
                }
                if (error != null) return@Button
                busy = true
                run {
                    try {
                        val urls = photos.map { Repo.uploadPhoto(compress(ctx, it)) }
                        Repo.createItem(NewItem(Repo.uid!!, title.trim(), desc.trim(), cat!!.id, p!!, cond!!, urls))
                        ctx.toast("Artículo publicado"); nav.popBackStack()
                    } finally { busy = false }
                }
            }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (busy) "Publicando..." else "Publicar") }
        }
    }
}

// ======================= MIS PUBLICACIONES =======================
@Composable fun MyListingsScreen(nav: NavController) {
    val run = rememberRunner()
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var del by remember { mutableStateOf<Item?>(null) }
    LaunchedEffect(tick) { items = runCatching { Repo.mine() }.getOrDefault(emptyList()) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Mis publicaciones", actions = {
                TextButton({ nav.navigate("orders/sell") }) { Text("Mis ventas") }
            })
            val list = items
            when {
                list == null -> Loading()
                list.isEmpty() -> Empty("Aún no tienes publicaciones.\nToca + para publicar tu primer artículo.")
                else -> LazyColumn(contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.id }) { i ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(8.dp)) {
                                AsyncImage(i.photos.firstOrNull(), null, Modifier.size(88.dp), contentScale = ContentScale.Crop)
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(i.title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                                    Text(money(i.price))
                                    AssistChip({}, { Text(when (i.status) { "available" -> "Disponible"; "sold" -> "Vendido"; else -> "Oculto por el admin" }) })
                                }
                            }
                            Row(Modifier.padding(horizontal = 8.dp)) {
                                TextButton({ nav.navigate("edit/${i.id}") }, enabled = i.status != "hidden") { Text("Editar") }
                                TextButton({ run { Repo.setItemStatus(i.id, "sold"); tick++ } }, enabled = i.status == "available") { Text("Marcar vendido") }
                                TextButton({ del = i }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton({ nav.navigate("publish") }, Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Publicar") }
    }
    del?.let { i ->
        AlertDialog({ del = null }, title = { Text("Eliminar publicación") }, text = { Text("¿Eliminar \"${i.title}\"? Esta acción no se puede deshacer.") },
            confirmButton = { TextButton({ del = null; run { Repo.deleteItem(i.id); tick++ } }) { Text("Eliminar") } },
            dismissButton = { TextButton({ del = null }) { Text("Cancelar") } })
    }
}

// ======================= EDITAR =======================
@Composable fun EditScreen(id: String, nav: NavController) {
    val ctx = LocalContext.current; val run = rememberRunner()
    var item by remember { mutableStateOf<Item?>(null) }
    var price by remember { mutableStateOf("") }; var desc by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { run { val i = Repo.item(id); item = i; price = i.price.toString(); desc = i.description } }

    Column(Modifier.fillMaxSize()) {
        TopBar("Editar publicación", { nav.popBackStack() })
        val i = item ?: return@Column Loading()
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(i.title, style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(price, { price = it }, Modifier.fillMaxWidth(), label = { Text("Precio") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth(), label = { Text("Descripción") }, minLines = 3)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ nav.popBackStack() }, Modifier.weight(1f)) { Text("Cancelar") }
                Button({
                    val p = price.toDoubleOrNull()
                    error = if (p == null || p <= 0 || desc.isBlank()) "El precio debe ser mayor a cero y la descripción no puede estar vacía" else null
                    if (error == null) run { Repo.updateItem(i.id, p!!, desc.trim()); ctx.toast("Publicación actualizada"); nav.popBackStack() }
                }, Modifier.weight(1f)) { Text("Guardar") }
            }
        }
    }
}
