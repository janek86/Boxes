package io.github.janek86.boxes

import android.app.Application
import androidx.room.Room
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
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
        val db = Room.databaseBuilder(this, BoxesDb::class.java, "boxes.db").build()
        Repository(client, db.dao(), PhotoFiles(this))
    }
}
