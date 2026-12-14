package com.campusbuy.app

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable data class Profile(
    val id: String, val name: String = "", val email: String = "", val role: String = "user",
    val suspended: Boolean = false, @SerialName("suspended_reason") val suspendedReason: String? = null)

@Serializable data class Category(val id: Int, val name: String, val active: Boolean = true)

@Serializable data class Item(
    val id: String, @SerialName("seller_id") val sellerId: String, val title: String,
    val description: String, @SerialName("category_id") val categoryId: Int, val price: Double,
    val condition: String, val photos: List<String> = emptyList(), val status: String = "available",
    @SerialName("created_at") val createdAt: String? = null)

@Serializable data class NewItem(
    @SerialName("seller_id") val sellerId: String, val title: String, val description: String,
    @SerialName("category_id") val categoryId: Int, val price: Double, val condition: String,
    val photos: List<String>)

@Serializable data class NameOnly(val name: String = "")

@Serializable data class OrderRow(
    val id: String, @SerialName("item_id") val itemId: String? = null,
    @SerialName("buyer_id") val buyerId: String, @SerialName("seller_id") val sellerId: String,
    @SerialName("item_title") val itemTitle: String = "", @SerialName("item_photo") val itemPhoto: String? = null,
    val price: Double = 0.0, val status: String, @SerialName("created_at") val createdAt: String? = null,
    val seller: NameOnly? = null, val buyer: NameOnly? = null)

@Serializable data class Message(
    val id: String, @SerialName("sender_id") val senderId: String, @SerialName("receiver_id") val receiverId: String,
    @SerialName("item_id") val itemId: String? = null, val content: String,
    @SerialName("created_at") val createdAt: String)

@Serializable data class NewMessage(
    @SerialName("sender_id") val senderId: String, @SerialName("receiver_id") val receiverId: String,
    val content: String)

@Serializable data class SellerStats(
    @SerialName("seller_id") val sellerId: String, @SerialName("avg_stars") val avg: Double = 0.0, val total: Long = 0)

@Serializable data class Rating(
    val stars: Int, @SerialName("created_at") val createdAt: String? = null, val buyer: NameOnly? = null)

@Serializable data class RatedRow(@SerialName("order_id") val orderId: String)

data class Filters(val cat: Int? = null, val min: Double? = null, val max: Double? = null,
                   val cond: String? = null, val sort: Int = 0)

val CONDITIONS = listOf("Nuevo", "Como nuevo", "Usado", "Con detalles")
val SORTS = listOf("Más recientes", "Precio: menor a mayor", "Precio: mayor a menor")
