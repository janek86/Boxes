package io.github.janek86.boxes

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.janek86.boxes.data.NewItem
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The main path through the real app. Needs `supabase start` on the development computer. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LocalServerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val repository get() = (ui.activity.application as BoxesApp).repository

    private fun click(text: Int) {
        val button = hasText(ui.activity.getString(text)) and hasClickAction()
        ui.waitUntilAtLeastOneExists(button, WAIT)
        ui.onNode(button).performClick()
    }

    private fun type(label: Int, text: String) {
        val field = hasText(ui.activity.getString(label)) and hasSetTextAction()
        ui.waitUntilAtLeastOneExists(field, WAIT)
        ui.onNode(field).performTextInput(text)
    }

    private fun waitFor(text: String) = ui.waitUntilAtLeastOneExists(hasText(text), WAIT)

    private fun register() {
        click(R.string.to_sign_up)
        type(R.string.email, "test-${UUID.randomUUID()}@example.test")
        type(R.string.password, "haslo-testowe-1")
        click(R.string.sign_up)
        waitFor(ui.activity.getString(R.string.home_setup_title))
    }

    @Before fun startSignedOut() = runBlocking {
        val status = repository.session.first { it !is SessionStatus.Initializing }
        if (status !is SessionStatus.NotAuthenticated) repository.signOut()
    }

    @Test fun catalogueAnItemAndKeepItPrivate() {
        register()
        type(R.string.home_name, "Dom testowy")
        type(R.string.your_name, "Ala")
        click(R.string.create_home)

        click(R.string.add_place)
        type(R.string.name, "Piwnica")
        click(R.string.save)
        waitFor("Piwnica")
        ui.onNode(hasText("Piwnica") and hasClickAction()).performClick()

        click(R.string.add_place)
        type(R.string.name, "Karton 7")
        click(R.string.save)
        waitFor("Karton 7")
        ui.onNode(hasText("Karton 7") and hasClickAction()).performClick()

        click(R.string.add_item)
        type(R.string.name, "Lampki choinkowe")
        ui.onNode(hasText(ui.activity.getString(R.string.save)) and hasClickAction())
            .performScrollTo().performClick()
        waitFor("Lampki choinkowe")

        photoIsUploadedOnceAndDownloadable()

        // Another Activity instance reads the same data.
        ui.activityRule.scenario.recreate()
        waitFor("Lampki choinkowe")

        // A box with something inside must stay.
        ui.onNodeWithContentDescription(ui.activity.getString(R.string.more)).performClick()
        click(R.string.delete_place)
        click(R.string.delete)
        waitFor(ui.activity.getString(R.string.error_place_not_empty))

        // A second account starts empty: register() ends on the "create a home" screen.
        runBlocking { repository.signOut() }
        register()
        runBlocking { assertTrue(repository.dao.households().first().isEmpty()) }
    }

    private fun photoIsUploadedOnceAndDownloadable() = runBlocking {
        val dao = repository.dao
        val home = dao.households().first().single()
        val box = dao.places(home.id).first().single { it.name == "Karton 7" }
        val item = dao.itemsIn(box.id).first().single()

        val source = File(ui.activity.cacheDir, "test.jpg")
        source.outputStream().use {
            Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val form = NewItem(item.id, home.id, box.id, item.name, "", 2, "clothes", null, null, listOf("rozmiar 128"),
            "for_sale", 2500, null)
        val photoId = UUID.randomUUID().toString()
        // Twice and as "new", like a retry after a lost reply.
        repeat(2) { repository.saveItem(form, isNew = true, photoId, Uri.fromFile(source)) }

        val saved = dao.itemsIn(box.id).first().single()
        assertEquals(2, saved.quantity)
        assertEquals(listOf("rozmiar 128"), saved.tags)
        assertEquals(2500L, saved.priceMinor)
        val photo = dao.photosOf(item.id).single()
        repository.photos.saved(photo.id).delete()
        assertTrue(repository.photoFile(photo).length() > 0)
        repository.sync()
        assertEquals(1, dao.itemsIn(box.id).first().size)
    }

    private companion object {
        const val WAIT = 20_000L
    }
}
