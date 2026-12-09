package io.github.janek86.boxes.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

class Converters {
    @TypeConverter fun fromList(list: List<String>): String = Json.encodeToString(list)
    @TypeConverter fun toList(text: String): List<String> = Json.decodeFromString(text)
}

@Dao
interface BoxesDao {
    @Query("SELECT * FROM households ORDER BY name, id")
    fun households(): Flow<List<Household>>

    @Query("SELECT * FROM places WHERE householdId = :householdId AND deletedAt IS NULL ORDER BY name COLLATE LOCALIZED")
    fun places(householdId: String): Flow<List<Place>>

    @Query("SELECT * FROM items WHERE placeId = :placeId AND deletedAt IS NULL ORDER BY name COLLATE LOCALIZED")
    fun itemsIn(placeId: String): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE householdId = :householdId AND deletedAt IS NULL")
    fun itemsOfHousehold(householdId: String): Flow<List<Item>>

    @Query("SELECT * FROM item_photos WHERE householdId = :householdId AND deletedAt IS NULL ORDER BY position, updatedAt DESC")
    fun photosOfHousehold(householdId: String): Flow<List<ItemPhoto>>

    @Query("SELECT * FROM items WHERE id = :id AND deletedAt IS NULL")
    suspend fun item(id: String): Item?

    /** Tags of every item, to suggest the ones the household already uses. */
    @Query("SELECT tags FROM items WHERE householdId = :householdId AND deletedAt IS NULL AND tags != '[]'")
    suspend fun tagListsIn(householdId: String): List<String>

    suspend fun tagsIn(householdId: String): List<List<String>> = tagListsIn(householdId).map(Converters()::toList)

    @Query(
        "SELECT p.* FROM item_photos p JOIN items i ON i.id = p.itemId " +
            "WHERE i.placeId = :placeId AND p.deletedAt IS NULL ORDER BY p.position, p.updatedAt DESC",
    )
    fun photosIn(placeId: String): Flow<List<ItemPhoto>>

    @Query("SELECT * FROM item_photos WHERE itemId = :itemId AND deletedAt IS NULL ORDER BY position, updatedAt DESC")
    suspend fun photosOf(itemId: String): List<ItemPhoto>

    @Query("SELECT newest FROM sync_state WHERE householdId = :householdId AND tableName = :table")
    suspend fun newest(householdId: String, table: String): String?

    @Upsert suspend fun saveHouseholds(rows: List<Household>)
    @Upsert suspend fun savePlaces(rows: List<Place>)
    @Upsert suspend fun saveItems(rows: List<Item>)
    @Upsert suspend fun savePhotos(rows: List<ItemPhoto>)
    @Upsert suspend fun saveSyncState(state: SyncState)

    @Query("DELETE FROM households WHERE id NOT IN (:ids)")
    suspend fun keepHouseholds(ids: List<String>)
    @Query("DELETE FROM places WHERE householdId NOT IN (:ids)")
    suspend fun keepPlaces(ids: List<String>)
    @Query("DELETE FROM items WHERE householdId NOT IN (:ids)")
    suspend fun keepItems(ids: List<String>)
    @Query("DELETE FROM item_photos WHERE householdId NOT IN (:ids)")
    suspend fun keepPhotos(ids: List<String>)
    @Query("DELETE FROM sync_state WHERE householdId NOT IN (:ids)")
    suspend fun keepSyncState(ids: List<String>)

    /** Also drops data of households the user no longer belongs to; an empty list drops everything. */
    @Transaction
    suspend fun replaceHouseholds(rows: List<Household>) {
        val ids = rows.map { it.id }
        keepHouseholds(ids)
        keepPlaces(ids)
        keepItems(ids)
        keepPhotos(ids)
        keepSyncState(ids)
        saveHouseholds(rows)
    }
}

@Database(
    entities = [Household::class, Place::class, Item::class, ItemPhoto::class, SyncState::class],
    version = 2,
)
@TypeConverters(Converters::class)
abstract class BoxesDb : RoomDatabase() {
    abstract fun dao(): BoxesDao
}
