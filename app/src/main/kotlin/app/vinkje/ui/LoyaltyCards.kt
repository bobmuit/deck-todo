package app.vinkje.ui

import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.vinkje.data.TaskEntity
import app.vinkje.data.TodoRepository
import app.vinkje.domain.Barcode
import com.google.mlkit.vision.barcode.common.Barcode as Scanned
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import kotlinx.coroutines.launch

/*
 * Loyalty cards: a barcode at the top of a list, for the till. They are cards in the
 * list's stack with a `Streepjescode` footer (see TaskBody.barcode), so they sync to
 * everyone who shares the list; a list without any looks exactly as before.
 */

private val TaskEntity.code: Barcode? get() = barcode?.let(Barcode::parse)

/** The cards above the tasks: one fills the width, more scroll sideways. Tap one to show it large. */
@Composable
fun LoyaltyCardStrip(cards: List<TaskEntity>, onOpen: (Int) -> Unit) {
    if (cards.size == 1) {
        CardTile(cards[0], Modifier.fillMaxWidth()) { onOpen(0) }
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(cards, key = { _, card -> card.id }) { i, card -> CardTile(card, Modifier.width(220.dp)) { onOpen(i) } }
        }
    }
}

@Composable
private fun CardTile(card: TaskEntity, modifier: Modifier, onClick: () -> Unit) {
    // White whatever the theme: a barcode needs dark bars on light.
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 0.dp,
        shadowElevation = 1.dp,
        modifier = modifier.padding(vertical = 4.dp).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(card.title, color = Color.Black, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            card.code?.let { BarcodeImage(it, Modifier.fillMaxWidth().height(44.dp)) }
        }
    }
}

/** Full screen at full brightness, swiping between the list's cards. */
@Composable
fun LoyaltyCardViewer(cards: List<TaskEntity>, start: Int, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The dialog has its own window; brightness set on it lasts while it shows.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.attributes = window?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { }
        }
        val pager = rememberPagerState(initialPage = start.coerceIn(0, (cards.size - 1).coerceAtLeast(0))) { cards.size }
        Box(Modifier.fillMaxSize().background(Color.White)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                val card = cards[page]
                Column(
                    Modifier.fillMaxSize().clickable(onClick = onDismiss).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(card.title, color = Color.Black, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                    val code = card.code
                    if (code != null) {
                        val square = code.format in SQUARE
                        BarcodeImage(code, if (square) Modifier.fillMaxWidth(0.8f).aspectRatio(1f) else Modifier.fillMaxWidth().height(160.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(code.value, color = Color.Black, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
                    }
                    if (cards.size > 1) {
                        Spacer(Modifier.height(32.dp))
                        Text("${page + 1} van ${cards.size} · veeg voor de volgende", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "Sluiten", tint = Color.Black)
            }
        }
    }
}

/** Draws the code module by module, so the bars stay sharp at any size. Unknown formats show nothing. */
@Composable
fun BarcodeImage(code: Barcode, modifier: Modifier) {
    val matrix = remember(code) { encode(code) } ?: return
    Canvas(modifier.background(Color.White)) {
        val square = code.format in SQUARE
        val cell = if (square) minOf(size.width / matrix.width, size.height / matrix.height) else size.width / matrix.width
        val rowHeight = if (square) cell else size.height / matrix.height
        val left = (size.width - cell * matrix.width) / 2
        val top = (size.height - rowHeight * matrix.height) / 2
        for (y in 0 until matrix.height) {
            var x = 0
            while (x < matrix.width) {
                if (!matrix[x, y]) { x++; continue }
                val runStart = x
                while (x < matrix.width && matrix[x, y]) x++
                drawRect(Color.Black, Offset(left + runStart * cell, top + y * rowHeight), Size((x - runStart) * cell, rowHeight))
            }
        }
    }
}

private val SQUARE = setOf("QR_CODE", "DATA_MATRIX", "AZTEC")

/** One module per cell, so drawing decides the size; 1D codes come out one row high. */
private fun encode(code: Barcode): BitMatrix? = runCatching {
    val format = BarcodeFormat.valueOf(code.format)
    val hints = mapOf(EncodeHintType.MARGIN to if (code.format in SQUARE) 1 else 8)
    MultiFormatWriter().encode(code.value, format, 0, 0, hints)
}.getOrNull()

/** ML Kit's format constants, as ZXing BarcodeFormat names. */
private fun formatName(scanned: Int): String? = when (scanned) {
    Scanned.FORMAT_EAN_13 -> "EAN_13"
    Scanned.FORMAT_EAN_8 -> "EAN_8"
    Scanned.FORMAT_UPC_A -> "UPC_A"
    Scanned.FORMAT_UPC_E -> "UPC_E"
    Scanned.FORMAT_CODE_128 -> "CODE_128"
    Scanned.FORMAT_CODE_39 -> "CODE_39"
    Scanned.FORMAT_CODE_93 -> "CODE_93"
    Scanned.FORMAT_ITF -> "ITF"
    Scanned.FORMAT_CODABAR -> "CODABAR"
    Scanned.FORMAT_QR_CODE -> "QR_CODE"
    Scanned.FORMAT_PDF417 -> "PDF_417"
    Scanned.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
    Scanned.FORMAT_AZTEC -> "AZTEC"
    else -> null
}

/**
 * "Klantenkaarten" from the list menu: the list's cards, renaming and removing them, and
 * adding one by scanning it or typing its number.
 */
@Composable
fun LoyaltyCardsDialog(repo: TodoRepository, listId: Long, cards: List<TaskEntity>, sharedWith: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<String?>(null) }
    var scanned by remember { mutableStateOf<Barcode?>(null) }
    var renaming by remember { mutableStateOf<TaskEntity?>(null) }
    var removing by remember { mutableStateOf<TaskEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun scan() {
        error = null
        GmsBarcodeScanning.getClient(context).startScan()
            .addOnSuccessListener { result ->
                val value = result.rawValue
                val format = formatName(result.format)
                if (value.isNullOrBlank() || format == null) error = "Deze code kan Vinkje niet weergeven. Typ het nummer in."
                else { scanned = Barcode(format, value); step = "name" }
            }
            .addOnFailureListener { error = "Scannen lukt niet op deze telefoon. Typ het nummer in." }
    }

    when {
        step == "name" && scanned != null -> NameDialog("Naam van de kaart", initial = "", confirm = "Toevoegen", onDismiss = { step = null; scanned = null }) { name ->
            val code = scanned!!
            step = null; scanned = null
            scope.launch { repo.addLoyaltyCard(listId, name.trim(), code) }
        }
        step == "type" -> TypeCardDialog(onDismiss = { step = null }) { name, number ->
            step = null
            scope.launch { repo.addLoyaltyCard(listId, name, Barcode.guess(number)) }
        }
        renaming != null -> NameDialog("Kaart hernoemen", initial = renaming!!.title, onDismiss = { renaming = null }) { name ->
            val id = renaming!!.id
            renaming = null
            scope.launch { repo.rename(id, name.trim()) }
        }
        removing != null -> ConfirmDialog(
            title = "Kaart verwijderen?",
            text = "„${removing!!.title}” verdwijnt van deze lijst" + (if (sharedWith.isNullOrEmpty()) "." else ", ook voor $sharedWith."),
            confirm = "Verwijderen",
            onDismiss = { removing = null },
        ) {
            val id = removing!!.id
            removing = null
            scope.launch { repo.delete(id) }
        }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Klantenkaarten") },
            text = {
                Column {
                    if (cards.isEmpty()) {
                        Text("Zet hier bijvoorbeeld je bonuskaart neer: hij staat dan bovenaan deze lijst, klaar voor de kassa." +
                            if (sharedWith.isNullOrEmpty()) "" else " Ook $sharedWith ziet hem.")
                    }
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(cards, key = { it.id }) { card ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(card.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(card.code?.value ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                IconButton(onClick = { renaming = card }) { Icon(Icons.Outlined.Edit, contentDescription = "Naam wijzigen") }
                                IconButton(onClick = { removing = card }) { Icon(Icons.Outlined.Delete, contentDescription = "Verwijderen") }
                            }
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = ::scan) { Text("Kaart scannen") }
                        TextButton(onClick = { error = null; step = "type" }) { Text("Nummer intypen") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Klaar") } },
        )
    }
}

@Composable
private fun TypeCardDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    val ok = name.isNotBlank() && number.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kaart toevoegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Naam") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = number, onValueChange = { number = it }, singleLine = true, label = { Text("Nummer onder de streepjes") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onConfirm(name.trim(), number.trim()) }) { Text("Toevoegen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}
