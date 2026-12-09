package io.github.janek86.boxes.ui

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.PhotoReadException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Runs one change at a time and keeps its progress and error for the screen. */
open class ActionViewModel : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    fun clearError() {
        error = null
    }

    protected fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Boxes", "Action failed: ${e.javaClass.simpleName}")
                error = errorText(e)
            } finally {
                busy = false
            }
        }
    }
}

@StringRes
fun errorText(e: Throwable): Int = when (e) {
    is HttpRequestException, is IOException -> R.string.error_offline
    is PhotoReadException -> R.string.error_photo
    is RestException -> serverErrorText(e.message.orEmpty())
    else -> R.string.error_unknown
}

/** The codes come from the database functions and from Supabase Auth. */
@StringRes
fun serverErrorText(message: String): Int = when {
    "place_not_empty" in message -> R.string.error_place_not_empty
    "place_cycle" in message -> R.string.error_place_cycle
    // Before "place_missing", which it contains.
    "target_place_missing" in message -> R.string.error_place_missing
    "item_missing" in message || "place_missing" in message -> R.string.error_moved_missing
    "invalid_credentials" in message || "Invalid login credentials" in message -> R.string.error_credentials
    "user_already_exists" in message || "already registered" in message -> R.string.error_user_exists
    else -> R.string.error_unknown
}
