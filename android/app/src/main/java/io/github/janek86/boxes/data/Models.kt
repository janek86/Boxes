package io.github.janek86.boxes.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Rows as the server sends them; the same classes are the offline copy in Room.

interface SyncedRow {
    val id: String
    val updatedAt: String
}

@Serializable
@Entity(tableName = "households")
data class Household(
    @PrimaryKey val id: String,
    val name: String,
)

@Serializable
@Entity(tableName = "places", indices = [Index("householdId")])
data class Place(
    @PrimaryKey override val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("parent_id") val parentId: String?,
    val name: String,
    val kind: String,
    @SerialName("qr_code") val qrCode: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("deleted_at") val deletedAt: String?,
) : SyncedRow

@Serializable
@Entity(tableName = "items", indices = [Index("householdId"), Index("placeId")])
data class Item(
    @PrimaryKey override val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("place_id") val placeId: String,
    val name: String,
    val description: String,
    val quantity: Int,
    val status: String,
    @SerialName("price_minor") val priceMinor: Long?,
    val currency: String,
    @SerialName("lent_to") val lentTo: String?,
    val category: String,
    val author: String?,
    val barcode: String?,
    val tags: List<String>,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("deleted_at") val deletedAt: String?,
) : SyncedRow

/** Item kinds as the server names them. */
object Category {
    const val OTHER = "other"
    const val BOOK = "book"
    const val CLOTHES = "clothes"
}

@Serializable
@Entity(tableName = "item_photos", indices = [Index("householdId"), Index("itemId")])
data class ItemPhoto(
    @PrimaryKey override val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("storage_path") val storagePath: String,
    val position: Int,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("deleted_at") val deletedAt: String?,
) : SyncedRow

/** Newest server time already downloaded for one table of one household. */
@Entity(tableName = "sync_state", primaryKeys = ["householdId", "tableName"])
data class SyncState(val householdId: String, val tableName: String, val newest: String)

// Request bodies. No default values: the serializer would leave those fields out.

@Serializable
data class NewPlace(
    val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("parent_id") val parentId: String?,
    val name: String,
    val kind: String,
)

@Serializable
data class PlaceChange(val name: String, val kind: String)

@Serializable
data class NewItem(
    val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("place_id") val placeId: String,
    val name: String,
    val description: String,
    val quantity: Int,
    val category: String,
    val author: String?,
    val barcode: String?,
    val tags: List<String>,
    val status: String,
    @SerialName("price_minor") val priceMinor: Long?,
    @SerialName("lent_to") val lentTo: String?,
) {
    fun change() =
        ItemChange(name, description, quantity, category, author, barcode, tags, status, priceMinor, lentTo)
}

@Serializable
data class ItemChange(
    val name: String,
    val description: String,
    val quantity: Int,
    val category: String,
    val author: String?,
    val barcode: String?,
    val tags: List<String>,
    val status: String,
    @SerialName("price_minor") val priceMinor: Long?,
    @SerialName("lent_to") val lentTo: String?,
)

@Serializable
data class NewPhoto(
    val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("storage_path") val storagePath: String,
    val position: Int,
)

@Serializable
data class MoveItems(
    @SerialName("item_ids") val itemIds: List<String>,
    @SerialName("target_place") val targetPlace: String,
)

/** A null parent puts the place at the top of the house. */
@Serializable
data class MovePlace(
    @SerialName("moved_place") val movedPlace: String,
    @SerialName("target_parent") val targetParent: String?,
)

@Serializable
data class Deletion(@SerialName("deleted_at") val deletedAt: String)

@Serializable
data class CreateHousehold(
    @SerialName("household_name") val householdName: String,
    @SerialName("member_name") val memberName: String,
)
