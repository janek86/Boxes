package io.github.janek86.boxes.data

import android.net.Uri
import android.util.Log
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Screens read the copy in Room. Every change goes to the server first, then into Room. */
class Repository(
    private val client: SupabaseClient,
    val dao: BoxesDao,
    val photos: PhotoFiles,
    val books: BookLookup,
) {
    private val syncLock = Mutex()
    val session = client.auth.sessionStatus

    suspend fun signIn(email: String, password: String) {
        clearLocalCopy()
        client.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    suspend fun signUp(email: String, password: String) {
        clearLocalCopy()
        client.auth.signUpWith(Email) {
            this.email = email
            this.password = password
        }
    }

    /** Works without internet too: the phone forgets the session even if the server can't be told. */
    suspend fun signOut() {
        try {
            client.auth.signOut(SignOutScope.LOCAL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Boxes", "Server sign-out failed: ${e.javaClass.simpleName}")
        }
        client.auth.clearSession()
        clearLocalCopy()
    }

    /** Also before signing in: a session can expire without signOut, leaving someone else's copy. */
    private suspend fun clearLocalCopy() = syncLock.withLock {
        dao.replaceHouseholds(emptyList())
        photos.clear()
    }

    suspend fun createHousehold(name: String, memberName: String) {
        client.postgrest.rpc("create_household", CreateHousehold(name, memberName))
        sync()
    }

    suspend fun sync() = syncLock.withLock {
        val households = client.from("households").select().decodeList<Household>()
        dao.replaceHouseholds(households)
        for (household in households) {
            pull<Place>(household.id, "places") { dao.savePlaces(it) }
            pull<Item>(household.id, "items") { dao.saveItems(it) }
            pull<ItemPhoto>(household.id, "item_photos") { dao.savePhotos(it) }
        }
    }

    /** Downloads rows changed since the last time, including deleted ones. */
    private suspend inline fun <reified T : SyncedRow> pull(
        householdId: String,
        table: String,
        save: (List<T>) -> Unit,
    ) {
        val previous = dao.newest(householdId, table)?.let(Instant::parse)
        // Overlap: a slow transaction can become visible after a newer one was downloaded.
        val since = previous?.minus(SYNC_OVERLAP)
        var newest = previous
        var lastId: String? = null
        do {
            val page = client.from(table).select {
                filter {
                    eq("household_id", householdId)
                    since?.let { gte("updated_at", it.toString()) }
                    lastId?.let { gt("id", it) }
                }
                order("id", Order.ASCENDING)
                limit(PAGE)
            }.decodeList<T>()
            save(page)
            val pageNewest = page.maxOfOrNull { OffsetDateTime.parse(it.updatedAt).toInstant() }
            if (pageNewest != null && (newest == null || pageNewest > newest)) newest = pageNewest
            lastId = page.lastOrNull()?.id
        } while (page.size >= PAGE)
        newest?.let { dao.saveSyncState(SyncState(householdId, table, it.toString())) }
    }

    suspend fun addPlace(place: NewPlace) {
        val row = client.from("places").insert(place) { select() }.decodeSingle<Place>()
        dao.savePlaces(listOf(row))
    }

    suspend fun changePlace(id: String, change: PlaceChange) {
        val row = client.from("places").update(change) {
            select()
            filter { eq("id", id) }
        }.decodeSingle<Place>()
        dao.savePlaces(listOf(row))
    }

    /** All or nothing, checked by the server; the history entry is written in the same step. */
    suspend fun moveItems(ids: List<String>, targetPlace: String) {
        client.postgrest.rpc("move_items", MoveItems(ids, targetPlace))
        val rows = client.from("items").select { filter { isIn("id", ids) } }.decodeList<Item>()
        dao.saveItems(rows)
    }

    /** Moves a place with everything inside; the server refuses to put it inside itself. */
    suspend fun movePlace(id: String, targetParent: String?) {
        client.postgrest.rpc("move_place", MovePlace(id, targetParent))
        val row = client.from("places").select { filter { eq("id", id) } }.decodeSingle<Place>()
        dao.savePlaces(listOf(row))
    }

    suspend fun deletePlace(id: String) {
        val row = client.from("places").update(Deletion(Instant.now().toString())) {
            select()
            filter { eq("id", id) }
        }.decodeSingle<Place>()
        dao.savePlaces(listOf(row))
    }

    /**
     * Saves a new or existing item. The ids are chosen by the form and stay the same when the
     * user retries, so a lost reply or a failed photo upload never creates a second item.
     */
    suspend fun saveItem(item: NewItem, isNew: Boolean, photoId: String, photo: Uri?) {
        // Read the photo first: an unreadable one should not leave a half-saved item.
        val bytes = photo?.let { photos.shrink(it) }

        val inserted = isNew && ignoringDuplicate {
            val row = client.from("items").insert(item) { select() }.decodeSingle<Item>()
            dao.saveItems(listOf(row))
        }
        if (!inserted) {
            val row = client.from("items").update(item.change()) {
                select()
                filter { eq("id", item.id) }
            }.decodeSingle<Item>()
            dao.saveItems(listOf(row))
        }
        if (bytes != null) savePhoto(item, photoId, bytes)
    }

    private suspend fun savePhoto(item: NewItem, photoId: String, bytes: ByteArray) {
        val old = dao.photosOf(item.id).filter { it.id != photoId }
        val path = "${item.householdId}/${item.id}/$photoId.jpg"
        ignoringDuplicate { client.storage.from(BUCKET).upload(path, bytes) }
        ignoringDuplicate {
            client.from("item_photos").insert(NewPhoto(photoId, item.householdId, item.id, path, 0))
        }
        val row = client.from("item_photos").select { filter { eq("id", photoId) } }.decodeSingle<ItemPhoto>()
        photos.store(photoId, bytes)
        dao.savePhotos(listOf(row))
        // One photo per item for now: the new one replaces the previous one.
        for (photo in old) {
            val deleted = client.from("item_photos").update(Deletion(Instant.now().toString())) {
                select()
                filter { eq("id", photo.id) }
            }.decodeSingle<ItemPhoto>()
            dao.savePhotos(listOf(deleted))
        }
    }

    suspend fun deleteItem(id: String) {
        val row = client.from("items").update(Deletion(Instant.now().toString())) {
            select()
            filter { eq("id", id) }
        }.decodeSingle<Item>()
        dao.saveItems(listOf(row))
    }

    /** The photo from the phone, downloaded on first use. */
    suspend fun photoFile(photo: ItemPhoto): File {
        val file = photos.saved(photo.id)
        if (file.exists()) return file
        return photos.store(photo.id, client.storage.from(BUCKET).downloadAuthenticated(photo.storagePath))
    }

    /** False when the row or file already exists, i.e. an earlier attempt got through. */
    private suspend fun ignoringDuplicate(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: RestException) {
        if (!e.isDuplicate()) throw e
        false
    }

    private companion object {
        const val BUCKET = "photos"
        const val PAGE = 500L
        val SYNC_OVERLAP: Duration = Duration.ofMinutes(5)
    }
}

private fun RestException.isDuplicate(): Boolean {
    val text = message.orEmpty()
    return "duplicate key" in text || "already exists" in text
}
