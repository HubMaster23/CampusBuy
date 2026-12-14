package com.campusbuy.app

import android.content.Context
import androidx.room.*
import kotlinx.serialization.json.Json

/** BASE DE DATOS LOCAL (Room / SQLite) — vive dentro del celular. */

@Entity(tableName = "favorites", primaryKeys = ["userId", "itemId"])
data class FavoriteEntity(val userId: String, val itemId: String)

@Entity(tableName = "cart", primaryKeys = ["userId", "itemId"])
data class CartEntity(val userId: String, val itemId: String)

/** Copia local de artículos traídos del servidor (permite usar la app sin conexión). */
@Entity(tableName = "cached_items")
data class CachedItem(
    @PrimaryKey val id: String, val sellerId: String, val title: String, val description: String,
    val categoryId: Int, val price: Double, val condition: String, val photos: String,
    val status: String, val createdAt: String?)

fun Item.toCache() = CachedItem(id, sellerId, title, description, categoryId, price, condition,
    Json.encodeToString(photos), status, createdAt)
fun CachedItem.toItem() = Item(id, sellerId, title, description, categoryId, price, condition,
    runCatching { Json.decodeFromString<List<String>>(photos) }.getOrDefault(emptyList()), status, createdAt)

@Dao
interface LocalDao {
    @Query("SELECT itemId FROM favorites WHERE userId = :u") suspend fun favs(u: String): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addFav(f: FavoriteEntity)
    @Query("DELETE FROM favorites WHERE userId = :u AND itemId = :i") suspend fun delFav(u: String, i: String)

    @Query("SELECT itemId FROM cart WHERE userId = :u") suspend fun cart(u: String): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addCart(c: CartEntity)
    @Query("DELETE FROM cart WHERE userId = :u AND itemId = :i") suspend fun delCart(u: String, i: String)
    @Query("DELETE FROM cart WHERE userId = :u") suspend fun clearCart(u: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun cache(items: List<CachedItem>)
    @Query("DELETE FROM cached_items WHERE status = 'available'") suspend fun clearAvailable()
    @Query("SELECT * FROM cached_items WHERE status = 'available'") suspend fun cachedAvailable(): List<CachedItem>
    @Query("SELECT * FROM cached_items WHERE id = :id") suspend fun cachedItem(id: String): CachedItem?
    @Query("SELECT * FROM cached_items WHERE id IN (:ids)") suspend fun cachedByIds(ids: List<String>): List<CachedItem>
}

@Database(entities = [FavoriteEntity::class, CartEntity::class, CachedItem::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): LocalDao
    companion object {
        lateinit var instance: AppDb
        fun init(c: Context) {
            instance = Room.databaseBuilder(c.applicationContext, AppDb::class.java, "campusbuy.db").build()
        }
    }
}
