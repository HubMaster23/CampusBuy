package com.campusbuy.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/** >>> CONFIGURA estos valores (Supabase > Project Settings > API) <<< */
object Config {
    const val URL = "https://kvuwqvvhnwkxemkiasph.supabase.co"
    const val ANON_KEY = "sb_publishable__d9tX_sb-LGxJRjHmQByug__adC-dG6"
    const val DOMAIN = "@tuxtla.tecnm.mx"
}

val supabase = createSupabaseClient(Config.URL, Config.ANON_KEY) {
    install(Auth)
    install(Postgrest)
    install(Storage)
    install(Realtime)
}

object Repo {
    val uid: String? get() = supabase.auth.currentUserOrNull()?.id

    // ---------- Sesión ----------
    suspend fun signUp(name: String, mail: String, pass: String) {
        supabase.auth.signUpWith(Email) {
            email = mail; password = pass
            data = buildJsonObject { put("name", name) }
        }
    }
    suspend fun signIn(mail: String, pass: String) {
        supabase.auth.signInWith(Email) { email = mail; password = pass }
        checkSuspended()
    }
    suspend fun signOut() = supabase.auth.signOut()
    suspend fun checkSuspended() {
        val p = profile(uid ?: return)
        if (p.suspended) {
            supabase.auth.signOut()
            throw Exception("Tu cuenta está suspendida. Motivo: ${p.suspendedReason ?: "no especificado"}")
        }
    }

    // ---------- Perfiles ----------
    suspend fun profile(id: String) =
        supabase.from("profiles").select { filter { eq("id", id) } }.decodeSingle<Profile>()
    suspend fun profiles(ids: List<String>): List<Profile> =
        if (ids.isEmpty()) emptyList() else supabase.from("profiles").select { filter { isIn("id", ids) } }.decodeList()
    suspend fun stats(id: String) =
        supabase.from("seller_stats").select { filter { eq("seller_id", id) } }.decodeList<SellerStats>().firstOrNull()
    suspend fun ratings(id: String) =
        supabase.from("ratings").select(Columns.raw("stars, created_at, buyer:profiles!buyer_id(name)")) {
            filter { eq("seller_id", id) }; order("created_at", Order.DESCENDING)
        }.decodeList<Rating>()

    // ---------- Catálogo ----------
    suspend fun categories() = supabase.from("categories").select {
        filter { eq("active", true) }; order("name", Order.ASCENDING)
    }.decodeList<Category>()

    /** true cuando la última consulta falló y se mostraron datos de la base local. */
    var offline by mutableStateOf(false)

    private suspend fun remoteCatalog(q: String, f: Filters) = supabase.from("items").select {
        filter {
            eq("status", "available")
            if (q.isNotBlank()) ilike("title", "%${q.trim()}%")
            f.cat?.let { eq("category_id", it) }
            f.min?.let { gte("price", it) }
            f.max?.let { lte("price", it) }
            f.cond?.let { eq("condition", it) }
        }
        when (f.sort) {
            1 -> order("price", Order.ASCENDING)
            2 -> order("price", Order.DESCENDING)
            else -> order("created_at", Order.DESCENDING)
        }
    }.decodeList<Item>()

    /** Remoto primero (Supabase); si no hay internet, usa la copia local (Room). */
    suspend fun catalog(q: String, f: Filters): List<Item> {
        val dao = AppDb.instance.dao()
        return try {
            val r = remoteCatalog(q, f)
            if (q.isBlank() && f == Filters()) dao.clearAvailable()   // catálogo completo: refresca la copia
            dao.cache(r.map { it.toCache() })
            offline = false; r
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            offline = true
            dao.cachedAvailable().map { it.toItem() }
                .filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) }
                .filter { f.cat == null || it.categoryId == f.cat }
                .filter { f.min == null || it.price >= f.min }
                .filter { f.max == null || it.price <= f.max }
                .filter { f.cond == null || it.condition == f.cond }
                .let { l -> when (f.sort) { 1 -> l.sortedBy { it.price }; 2 -> l.sortedByDescending { it.price }
                    else -> l.sortedByDescending { it.createdAt } } }
        }
    }

    suspend fun item(id: String): Item {
        val dao = AppDb.instance.dao()
        return try {
            supabase.from("items").select { filter { eq("id", id) } }.decodeSingle<Item>().also { dao.cache(listOf(it.toCache())) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { dao.cachedItem(id)?.toItem() ?: throw e }
    }

    suspend fun itemsByIds(ids: List<String>): List<Item> {
        if (ids.isEmpty()) return emptyList()
        val dao = AppDb.instance.dao()
        return try {
            supabase.from("items").select { filter { isIn("id", ids) } }.decodeList<Item>().also { dao.cache(it.map { x -> x.toCache() }) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { dao.cachedByIds(ids).map { it.toItem() } }
    }

    // ---------- Vendedor ----------
    suspend fun mine() = supabase.from("items").select {
        filter { eq("seller_id", uid!!) }; order("created_at", Order.DESCENDING)
    }.decodeList<Item>()

    suspend fun uploadPhoto(bytes: ByteArray): String {
        val path = "$uid/${UUID.randomUUID()}.jpg"
        val bucket = supabase.storage.from("item-photos")
        bucket.upload(path, bytes)
        return bucket.publicUrl(path)
    }
    suspend fun createItem(i: NewItem) { supabase.from("items").insert(i) }
    suspend fun updateItem(id: String, price: Double, desc: String) {
        supabase.from("items").update(buildJsonObject { put("price", price); put("description", desc) }) {
            filter { eq("id", id) }
        }
    }
    suspend fun setItemStatus(id: String, status: String) {
        supabase.from("items").update(buildJsonObject { put("status", status) }) { filter { eq("id", id) } }
    }
    suspend fun deleteItem(id: String) { supabase.from("items").delete { filter { eq("id", id) } } }

    // ---------- Pedidos ----------
    suspend fun confirmOrder(itemId: String) {
        supabase.from("orders").insert(buildJsonObject { put("item_id", itemId) })
    }
    private const val ORDER_COLS = "*, seller:profiles!seller_id(name), buyer:profiles!buyer_id(name)"
    suspend fun purchases() = supabase.from("orders").select(Columns.raw(ORDER_COLS)) {
        filter { eq("buyer_id", uid!!) }; order("created_at", Order.DESCENDING)
    }.decodeList<OrderRow>()
    suspend fun sales() = supabase.from("orders").select(Columns.raw(ORDER_COLS)) {
        filter { eq("seller_id", uid!!) }; order("created_at", Order.DESCENDING)
    }.decodeList<OrderRow>()
    suspend fun setOrderStatus(id: String, status: String) {
        supabase.from("orders").update(buildJsonObject { put("status", status) }) { filter { eq("id", id) } }
    }
    suspend fun ratedOrderIds() = supabase.from("ratings").select(Columns.list("order_id")) {
        filter { eq("buyer_id", uid!!) }
    }.decodeList<RatedRow>().map { it.orderId }.toSet()
    suspend fun rate(o: OrderRow, stars: Int) {
        supabase.from("ratings").insert(buildJsonObject {
            put("order_id", o.id); put("seller_id", o.sellerId); put("buyer_id", uid!!); put("stars", stars)
        })
    }

    // ---------- Chat ----------
    suspend fun allMessages() = supabase.from("messages").select {
        order("created_at", Order.DESCENDING); limit(300)
    }.decodeList<Message>()
    suspend fun chat(other: String) = supabase.from("messages").select {
        filter { or { eq("sender_id", other); eq("receiver_id", other) } }   // RLS limita a mis mensajes
        order("created_at", Order.ASCENDING)
    }.decodeList<Message>()
    suspend fun send(to: String, text: String) {
        supabase.from("messages").insert(NewMessage(uid!!, to, text.trim()))
    }

    // ---------- Reportes ----------
    suspend fun report(itemId: String, reason: String) {
        supabase.from("reports").insert(buildJsonObject {
            put("item_id", itemId); put("reporter_id", uid!!); put("reason", reason)
        })
    }
}

/** Favoritos y carrito: se guardan en la BASE DE DATOS LOCAL (Room) por usuario. */
object Local {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao get() = AppDb.instance.dao()
    var favs by mutableStateOf(setOf<String>()); private set
    var cart by mutableStateOf(setOf<String>()); private set

    fun init(c: Context) { AppDb.init(c) }
    suspend fun load() {
        val u = Repo.uid ?: return
        favs = dao.favs(u).toSet(); cart = dao.cart(u).toSet()
    }
    fun toggleFav(id: String) {
        val u = Repo.uid ?: return
        if (id in favs) { favs = favs - id; scope.launch { dao.delFav(u, id) } }
        else { favs = favs + id; scope.launch { dao.addFav(FavoriteEntity(u, id)) } }
    }
    fun addCart(id: String): Boolean {
        val u = Repo.uid ?: return false
        if (id in cart) return false
        cart = cart + id; scope.launch { dao.addCart(CartEntity(u, id)) }; return true
    }
    fun removeCart(id: String) { val u = Repo.uid ?: return; cart = cart - id; scope.launch { dao.delCart(u, id) } }
    fun clearCart() { val u = Repo.uid ?: return; cart = emptySet(); scope.launch { dao.clearCart(u) } }
}
