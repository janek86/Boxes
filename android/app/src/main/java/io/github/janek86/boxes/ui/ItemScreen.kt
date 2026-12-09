package io.github.janek86.boxes.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.BookInfo
import io.github.janek86.boxes.data.BookNotFoundException
import io.github.janek86.boxes.data.Category
import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.ItemPhoto
import io.github.janek86.boxes.data.NewItem
import io.github.janek86.boxes.data.Repository
import io.github.janek86.boxes.domain.MAX_TAGS
import io.github.janek86.boxes.domain.Status
import io.github.janek86.boxes.domain.placePaths
import io.github.janek86.boxes.domain.parsePrice
import io.github.janek86.boxes.domain.priceText
import io.github.janek86.boxes.domain.MAX_TAG_LENGTH
import io.github.janek86.boxes.domain.cleanTag
import io.github.janek86.boxes.domain.isbn13
import io.github.janek86.boxes.domain.suggestTags
import io.github.janek86.boxes.domain.toggle
import io.github.janek86.boxes.domain.withTag
import io.github.janek86.boxes.domain.withoutTag
import java.io.File
import java.util.UUID
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

fun newId(): String = UUID.randomUUID().toString()

private val categories = listOf(
    Category.OTHER to R.string.category_other,
    Category.BOOK to R.string.category_book,
    Category.CLOTHES to R.string.category_clothes,
)

class ItemViewModel(
    val repository: Repository,
    private val householdId: String,
    private val placeId: String,
    val itemId: String?,
) : ActionViewModel() {
    var lookupBusy by mutableStateOf(false)
        private set
    @get:StringRes
    var lookupMessage by mutableStateOf<Int?>(null)
        private set
    /** A book found in a catalogue, waiting to be copied into the form. */
    var found by mutableStateOf<BookInfo?>(null)
        private set

    val places = repository.dao.places(householdId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Where the item is now; changes when it is moved from this screen. */
    var currentPlace by mutableStateOf(placeId)
        private set
    var moved by mutableStateOf(false)
        private set

    fun move(target: String, done: () -> Unit) = run {
        repository.moveItems(listOf(requireNotNull(itemId)), target)
        currentPlace = target
        moved = true
        done()
    }

    suspend fun load(): Pair<Item?, ItemPhoto?> = itemId
        ?.let { repository.dao.item(it) to repository.dao.photosOf(it).firstOrNull() }
        ?: (null to null)

    suspend fun usedTags(): List<List<String>> = repository.dao.tagsIn(householdId)

    fun showLookupMessage(@StringRes message: Int?) {
        lookupMessage = message
    }

    fun foundUsed() {
        found = null
    }

    /** Finds the book with this ISBN in public catalogues. */
    fun lookup(code: String) {
        if (lookupBusy) return
        val isbn = isbn13(code) ?: return showLookupMessage(R.string.book_not_isbn)
        lookupBusy = true
        lookupMessage = null
        viewModelScope.launch {
            try {
                found = repository.books.find(isbn)
                lookupMessage = R.string.book_found
            } catch (e: CancellationException) {
                throw e
            } catch (_: BookNotFoundException) {
                lookupMessage = R.string.book_not_found
            } catch (_: Exception) {
                lookupMessage = R.string.book_offline
            } finally {
                lookupBusy = false
            }
        }
    }

    fun save(item: NewItem, photoId: String, photo: Uri?, done: () -> Unit) = run {
        repository.saveItem(item.copy(householdId = householdId, placeId = placeId), isNew = itemId == null, photoId, photo)
        done()
    }

    fun delete(id: String, done: () -> Unit) = run {
        repository.deleteItem(id)
        done()
    }
}

/** What is stored as the barcode: an ISBN always as 13 digits, any other code as typed. */
fun storedBarcode(text: String): String? =
    isbn13(text) ?: text.filter { it.isLetterOrDigit() || it == '-' }.take(64).ifEmpty { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemScreen(model: ItemViewModel, onClose: () -> Unit) {
    // Saved state: the form must survive the trip to the camera app.
    var id by rememberSaveable { mutableStateOf(model.itemId ?: newId()) }
    var loaded by rememberSaveable { mutableStateOf(model.itemId == null) }
    var category by rememberSaveable { mutableStateOf(Category.OTHER) }
    var name by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var barcode by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf(listOf<String>()) }
    var description by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("1") }
    var status by rememberSaveable { mutableStateOf(Status.KEEP) }
    var price by rememberSaveable { mutableStateOf("") }
    var lentTo by rememberSaveable { mutableStateOf("") }
    var photoId by rememberSaveable { mutableStateOf(newId()) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraTarget by rememberSaveable { mutableStateOf<Uri?>(null) }
    var lastSaved by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var moveOpen by rememberSaveable { mutableStateOf(false) }
    val places by model.places.collectAsStateWithLifecycle()
    val savedPhoto by produceState<ItemPhoto?>(null) { value = model.load().second }
    val usedTags by produceState(emptyList<List<String>>(), lastSaved) { value = model.usedTags() }

    LaunchedEffect(Unit) {
        if (!loaded) {
            val item = model.load().first ?: return@LaunchedEffect onClose()
            category = item.category
            name = item.name
            author = item.author.orEmpty()
            barcode = item.barcode.orEmpty()
            tags = item.tags
            description = item.description
            quantity = item.quantity.toString()
            status = item.status
            price = priceText(item.priceMinor)
            lentTo = item.lentTo.orEmpty()
            loaded = true
        }
    }

    // A found book fills the form; the user still checks it and saves.
    LaunchedEffect(model.found) {
        val book = model.found ?: return@LaunchedEffect
        name = book.title
        book.author?.let { author = it }
        if (description.isBlank()) description = listOfNotNull(book.publisher, book.year).joinToString(", ")
        model.foundUsed()
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun scan() {
        model.showLookupMessage(null)
        scope.launch {
            try {
                scanBarcode(context)?.let { code ->
                    barcode = code
                    model.lookup(code)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ScanException) {
                model.showLookupMessage(R.string.scan_failed)
            }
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

    val isBook = category == Category.BOOK
    val count = quantity.toIntOrNull()?.takeIf { it > 0 }
    // An empty price is fine: not every item for sale has one yet.
    val priceMinor = parsePrice(price)
    val priceValid = !Status.hasPrice(status) || price.isBlank() || priceMinor != null
    val canSave = loaded && !model.busy && name.isNotBlank() && count != null && priceValid
    fun save(done: () -> Unit) {
        val item = NewItem(
            id = id,
            householdId = "",
            placeId = "",
            name = name.trim(),
            description = description.trim(),
            quantity = count ?: 1,
            category = category,
            author = author.trim().takeIf { isBook && it.isNotEmpty() },
            barcode = if (isBook) storedBarcode(barcode) else null,
            tags = tags,
            status = status,
            priceMinor = priceMinor.takeIf { Status.hasPrice(status) },
            lentTo = lentTo.trim().takeIf { status == Status.LENT && it.isNotEmpty() },
        )
        model.save(item, photoId, photo, done)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (model.itemId == null) R.string.new_item else R.string.edit_item)) },
                navigationIcon = { BackButton(onClose) },
                actions = {
                    if (model.itemId != null) {
                        TextButton({
                            model.clearError()
                            moveOpen = true
                        }, enabled = loaded) { Text(stringResource(R.string.move)) }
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
            if (model.moved) {
                val path = remember(places, model.currentPlace) { placePaths(places)[model.currentPlace] }
                path?.let { Text(stringResource(R.string.moved_to, it), color = MaterialTheme.colorScheme.primary) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { (value, label) ->
                    FilterChip(category == value, { category = value }, { Text(stringResource(label)) })
                }
            }
            if (isBook) {
                BookCode(
                    barcode = barcode,
                    onBarcode = { barcode = it },
                    busy = model.lookupBusy,
                    message = model.lookupMessage,
                    onScan = ::scan,
                    onFind = { model.lookup(barcode) },
                )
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
                label = { Text(stringResource(if (isBook) R.string.title else R.string.name)) },
                singleLine = true, keyboardOptions = sentences,
            )
            if (isBook) {
                OutlinedTextField(
                    author, { author = it.take(200) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.author)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
            }
            OutlinedTextField(
                quantity, { text -> quantity = text.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.quantity)) },
                singleLine = true,
                isError = count == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            StatusFields(status, { status = it }, price, { price = it }, priceValid, lentTo, { lentTo = it })
            val groups = clothesGroups()
            if (category == Category.CLOTHES) ClothesTags(groups, tags) { tags = tags.toggle(it) }
            // Ready-made tags are already shown as chips above; only the user's own are listed here.
            val shown = if (category == Category.CLOTHES) groups.flatMap { it.tags }.map { it.second } else emptyList()
            TagEditor(tags, tags.filterNot { tag -> shown.any { it.equals(tag, ignoreCase = true) } }, usedTags) {
                tags = it
            }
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
                        // Kind and status stay: books, or things to sell, usually come one after another.
                        lastSaved = name.trim()
                        id = newId()
                        photoId = newId()
                        photo = null
                        name = ""
                        author = ""
                        barcode = ""
                        tags = emptyList()
                        description = ""
                        quantity = "1"
                        price = ""
                        lentTo = ""
                        model.showLookupMessage(null)
                    }
                }, Modifier.fillMaxWidth(), enabled = canSave) { Text(stringResource(R.string.save_and_next)) }
            }
        }
    }

    if (moveOpen) {
        MoveDialog(places, moving = null, current = model.currentPlace, allowTop = false, model, { moveOpen = false }) {
            target -> target?.let { model.move(it) { moveOpen = false } }
        }
    }

    if (confirmDelete) {
        ConfirmDelete(stringResource(R.string.delete_item_question), model, { confirmDelete = false }) {
            model.delete(id, onClose)
        }
    }
}

@Composable
private fun BookCode(
    barcode: String,
    onBarcode: (String) -> Unit,
    busy: Boolean,
    @StringRes message: Int?,
    onScan: () -> Unit,
    onFind: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Button(onScan, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.scan_barcode)) }
    OutlinedTextField(
        barcode,
        { text -> onBarcode(text.filter { it.isDigit() || it in "Xx-" }.take(20)) },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.barcode)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onFind() }),
        trailingIcon = {
            TextButton(onFind, enabled = !busy && barcode.isNotBlank()) { Text(stringResource(R.string.find_book)) }
        },
    )
    if (busy) {
        Text(stringResource(R.string.finding_book), style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    message?.let {
        val color = if (it == R.string.book_found) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        Text(stringResource(it), color = color, style = MaterialTheme.typography.bodySmall)
    }
}

/** A titled group of ready-made tags: what the chip says, and the tag saved on the item. */
private class TagGroup(@StringRes val title: Int, val tags: List<Pair<String, String>>)

@Composable
private fun clothesGroups(): List<TagGroup> {
    val sizeTag = stringResource(R.string.size_tag)
    val forWhom = stringArrayResource(R.array.clothes_for_kids) + stringArrayResource(R.array.clothes_for_adults)
    val sizes = stringArrayResource(R.array.clothes_sizes)
    val kidSizes = stringArrayResource(R.array.clothes_kid_sizes)
    val condition = stringArrayResource(R.array.clothes_condition)
    val season = stringArrayResource(R.array.clothes_season)
    fun plain(values: Array<String>) = values.map { it to it }
    fun sized(values: Array<String>) = values.map { it to sizeTag.format(it) }
    return listOf(
        TagGroup(R.string.tags_for, plain(forWhom)),
        TagGroup(R.string.tags_size, sized(sizes)),
        TagGroup(R.string.tags_kid_size, sized(kidSizes)),
        TagGroup(R.string.tags_condition, plain(condition)),
        TagGroup(R.string.tags_season, plain(season)),
    )
}

@Composable
private fun ClothesTags(groups: List<TagGroup>, tags: List<String>, onToggle: (String) -> Unit) {
    fun has(tag: String) = tags.any { it.equals(tag, ignoreCase = true) }
    // Children's sizes only for children's clothes, so the list stays short.
    val kidTags = stringArrayResource(R.array.clothes_for_kids)
    val kidSizes = groups.first { it.title == R.string.tags_kid_size }
    val showKidSizes = kidTags.any(::has) || kidSizes.tags.any { has(it.second) }
    for (group in groups) {
        if (group === kidSizes && !showKidSizes) continue
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(group.title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.tags.forEach { (label, tag) ->
                    FilterChip(has(tag), { onToggle(tag) }, { Text(label) })
                }
            }
        }
    }
}

/** The user's own tags: remove by tapping, add by typing, with tags used before as suggestions. */
@Composable
private fun TagEditor(tags: List<String>, own: List<String>, used: List<List<String>>, onChange: (List<String>) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var typed by rememberSaveable { mutableStateOf("") }
        fun add(tag: String) {
            onChange(tags.withTag(tag))
            typed = ""
        }
        Text(stringResource(R.string.tags), style = MaterialTheme.typography.titleSmall)
        if (own.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                own.forEach { tag ->
                    InputChip(
                        selected = true,
                        onClick = { onChange(tags.withoutTag(tag)) },
                        label = { Text(tag) },
                        trailingIcon = {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                stringResource(R.string.remove_tag, tag),
                                Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        }
        val canAdd = cleanTag(typed).isNotEmpty() && tags.size < MAX_TAGS
        OutlinedTextField(
            typed, { typed = it.take(MAX_TAG_LENGTH) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.new_tag)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canAdd) add(typed) }),
            trailingIcon = { TextButton({ add(typed) }, enabled = canAdd) { Text(stringResource(R.string.add)) } },
        )
        val suggestions = remember(typed, tags, used) { suggestTags(used, typed, tags) }
        if (suggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { tag -> SuggestionChip({ add(tag) }, { Text(tag) }) }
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
