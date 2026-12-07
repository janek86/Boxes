package io.github.janek86.boxes.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.ItemPhoto
import io.github.janek86.boxes.data.NewItem
import io.github.janek86.boxes.data.Repository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException

fun newId(): String = UUID.randomUUID().toString()

class ItemViewModel(
    val repository: Repository,
    private val householdId: String,
    private val placeId: String,
    val itemId: String?,
) : ActionViewModel() {
    suspend fun load(): Pair<Item?, ItemPhoto?> = itemId
        ?.let { repository.dao.item(it) to repository.dao.photosOf(it).firstOrNull() }
        ?: (null to null)

    fun save(
        id: String,
        name: String,
        description: String,
        quantity: Int,
        photoId: String,
        photo: Uri?,
        done: () -> Unit,
    ) = run {
        val item = NewItem(id, householdId, placeId, name.trim(), description.trim(), quantity)
        repository.saveItem(item, isNew = itemId == null, photoId, photo)
        done()
    }

    fun delete(id: String, done: () -> Unit) = run {
        repository.deleteItem(id)
        done()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemScreen(model: ItemViewModel, onClose: () -> Unit) {
    // Saved state: the form must survive the trip to the camera app.
    var id by rememberSaveable { mutableStateOf(model.itemId ?: newId()) }
    var loaded by rememberSaveable { mutableStateOf(model.itemId == null) }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("1") }
    var photoId by rememberSaveable { mutableStateOf(newId()) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraTarget by rememberSaveable { mutableStateOf<Uri?>(null) }
    var lastSaved by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val savedPhoto by produceState<ItemPhoto?>(null) { value = model.load().second }

    LaunchedEffect(Unit) {
        if (!loaded) {
            val item = model.load().first ?: return@LaunchedEffect onClose()
            name = item.name
            description = item.description
            quantity = item.quantity.toString()
            loaded = true
        }
    }

    fun use(uri: Uri) {
        photo = uri
        photoId = newId() // a different picture is a different photo, also after a failed save
    }
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken ->
        if (taken) cameraTarget?.let(::use)
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(::use) }
    val pickPhoto = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    val count = quantity.toIntOrNull()?.takeIf { it > 0 }
    val canSave = loaded && !model.busy && name.isNotBlank() && count != null
    fun save(done: () -> Unit) = model.save(id, name, description, count ?: 1, photoId, photo, done)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (model.itemId == null) R.string.new_item else R.string.edit_item)) },
                navigationIcon = { BackButton(onClose) },
                actions = {
                    if (model.itemId != null) {
                        TextButton({
                            model.clearError()
                            confirmDelete = true
                        }) { Text(stringResource(R.string.delete)) }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            lastSaved?.let {
                Text(stringResource(R.string.item_saved, it), color = MaterialTheme.colorScheme.primary)
            }
            val big = Modifier.fillMaxWidth().height(220.dp)
            val stored = savedPhoto
            if (photo != null) Picture(photo, big) else if (stored != null) SavedPhoto(model.repository, stored, big)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({
                    val target = model.repository.photos.newCameraUri()
                    cameraTarget = target
                    try {
                        camera.launch(target)
                    } catch (_: ActivityNotFoundException) {
                        pickPhoto() // no camera app on this device
                    }
                }, Modifier.weight(1f)) { Text(stringResource(R.string.take_photo)) }
                OutlinedButton(pickPhoto, Modifier.weight(1f)) { Text(stringResource(R.string.pick_photo)) }
            }
            val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            OutlinedTextField(
                name, { name = it.take(200) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.name)) }, singleLine = true, keyboardOptions = sentences,
            )
            OutlinedTextField(
                quantity, { text -> quantity = text.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.quantity)) },
                singleLine = true,
                isError = count == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                description, { description = it.take(5000) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.description)) }, minLines = 2, keyboardOptions = sentences,
            )
            ErrorText(model.error)
            Button({ save(onClose) }, Modifier.fillMaxWidth(), enabled = canSave) {
                Text(stringResource(R.string.save))
            }
            if (model.itemId == null) {
                OutlinedButton({
                    save {
                        lastSaved = name.trim()
                        id = newId()
                        photoId = newId()
                        photo = null
                        name = ""
                        description = ""
                        quantity = "1"
                    }
                }, Modifier.fillMaxWidth(), enabled = canSave) { Text(stringResource(R.string.save_and_next)) }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDelete(stringResource(R.string.delete_item_question), model, { confirmDelete = false }) {
            model.delete(id, onClose)
        }
    }
}

/** A photo from the server; stays blank when it was never downloaded and there is no internet. */
@Composable
fun SavedPhoto(repository: Repository, photo: ItemPhoto, modifier: Modifier) {
    val file by produceState<File?>(null, photo.id) {
        value = try {
            repository.photoFile(photo)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    Picture(file, modifier)
}

@Composable
private fun Picture(model: Any?, modifier: Modifier) = AsyncImage(
    model, stringResource(R.string.photo), modifier.clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop,
)
