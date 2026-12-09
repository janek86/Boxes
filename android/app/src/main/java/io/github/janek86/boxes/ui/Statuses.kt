package io.github.janek86.boxes.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.domain.Status
import io.github.janek86.boxes.domain.formatPrice

val statusLabels = listOf(
    Status.KEEP to R.string.status_keep,
    Status.FOR_SALE to R.string.status_for_sale,
    Status.TO_GIVE to R.string.status_to_give,
    Status.LENT to R.string.status_lent,
    Status.SOLD to R.string.status_sold,
    Status.GIVEN to R.string.status_given,
    Status.DISCARDED to R.string.status_discarded,
)

@StringRes
fun statusLabel(status: String): Int = statusLabels.firstOrNull { it.first == status }?.second ?: R.string.status_keep

/** Status chips, with the price or the borrower when the status needs one. */
@Composable
fun StatusFields(
    status: String,
    onStatus: (String) -> Unit,
    price: String,
    onPrice: (String) -> Unit,
    priceValid: Boolean,
    lentTo: String,
    onLentTo: (String) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(stringResource(R.string.status), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        statusLabels.forEach { (value, label) ->
            FilterChip(status == value, { onStatus(value) }, { Text(stringResource(label)) })
        }
    }
    if (Status.hasPrice(status)) {
        OutlinedTextField(
            price, { text -> onPrice(text.filter { it.isDigit() || it in ",. " }.take(16)) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.price)) },
            singleLine = true,
            isError = !priceValid,
            supportingText = if (priceValid) null else { { Text(stringResource(R.string.price_invalid)) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
    if (status == Status.LENT) {
        OutlinedTextField(
            lentTo, { onLentTo(it.take(100)) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.lent_to)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
    }
}

/** Status, author, quantity and tags under the item's name; null when there is nothing to say. */
@Composable
fun itemDetails(item: Item): String? {
    val status = when {
        item.status == Status.KEEP -> null
        item.status == Status.LENT && !item.lentTo.isNullOrBlank() -> stringResource(R.string.lent_to_short, item.lentTo)
        Status.hasPrice(item.status) && item.priceMinor != null ->
            stringResource(statusLabel(item.status)) + " " + stringResource(R.string.price_pln, formatPrice(item.priceMinor))
        else -> stringResource(statusLabel(item.status))
    }
    val quantity = if (item.quantity > 1) stringResource(R.string.quantity_short, item.quantity) else null
    return listOfNotNull(status, item.author, quantity, item.tags.joinToString(", ").ifEmpty { null })
        .joinToString(" · ").ifEmpty { null }
}
