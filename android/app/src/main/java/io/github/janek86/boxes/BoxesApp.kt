package io.github.janek86.boxes

import android.app.Application
import androidx.room.Room
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.janek86.boxes.data.BookLookup
import io.github.janek86.boxes.data.BoxesDb
import io.github.janek86.boxes.data.PhotoFiles
import io.github.janek86.boxes.data.Repository

class BoxesApp : Application() {
    val repository by lazy {
        val client = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
            install(Auth)
            install(Postgrest)
            install(Storage)
        }
        // The database is only a copy of the server: after an update it is downloaded again.
        val db = Room.databaseBuilder(this, BoxesDb::class.java, "boxes.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
        Repository(client, db.dao(), PhotoFiles(this), BookLookup())
    }
}
