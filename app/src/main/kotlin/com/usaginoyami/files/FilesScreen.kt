package com.usaginoyami.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR"))
fun formatDate(millis: Long): String = dateFormat.format(Date(millis))

private sealed interface Prompt {
    data object NewFolder : Prompt
    data class Rename(val file: File) : Prompt
    data object Convert : Prompt
    data object ConfirmDelete : Prompt
}

@Composable
fun FilesApp(
    vm: FilesViewModel,
    imageLoader: ImageLoader,
    onCyclePalette: () -> Unit,
    onOpenFile: (File) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        val m = vm.message
        if (m != null) {
            snackbar.showSnackbar(m)
            vm.consumeMessage()
        }
    }
    BackHandler(enabled = vm.canGoBack) { vm.back() }

    Scaffold(
        containerColor = UsagiColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (vm.screen) {
                FilesViewModel.Screen.BROWSER -> BrowserScreen(vm, imageLoader, onCyclePalette, onOpenFile)
                FilesViewModel.Screen.TRASH -> TrashScreen(vm)
                FilesViewModel.Screen.DUPLICATES -> DuplicatesScreen(vm, imageLoader)
            }
            if (vm.busy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    color = LocalUsagiPalette.current.glow,
                    trackColor = UsagiColors.Surface,
                )
            }
        }
    }
}

@Composable
private fun BrowserScreen(
    vm: FilesViewModel,
    imageLoader: ImageLoader,
    onCyclePalette: () -> Unit,
    onOpenFile: (File) -> Unit,
) {
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    val items = vm.searchResults ?: vm.entries
    val searching = vm.searchResults != null

    val onItemClick: (File) -> Unit = { file ->
        when {
            vm.selection.isNotEmpty() -> vm.toggleSelect(file)
            file.isDirectory -> vm.open(file)
            else -> onOpenFile(file)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "🐰 " + (vm.currentDir.path.removePrefix(vm.root.path).ifEmpty { "/" }),
            color = UsagiColors.Silver,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UsagiChip("↑ SUBIR", { vm.up() })
            UsagiChip(if (vm.grid) "LISTA" else "GRADE", { vm.toggleGrid() })
            UsagiChip("ORDEM: ${vm.sortBy.label}", { vm.cycleSort() })
            UsagiChip(if (vm.showHidden) "OCULTOS: SIM" else "OCULTOS: NÃO", { vm.toggleHidden() })
            UsagiChip("+ PASTA", { prompt = Prompt.NewFolder })
            UsagiChip("🗑 LIXEIRA", { vm.openTrash() })
            UsagiChip("DUPLICADOS", { vm.openDuplicates() })
            UsagiChip("TEMA", onCyclePalette)
        }
        Spacer(Modifier.height(8.dp))
        SearchField(vm)
        Spacer(Modifier.height(8.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                vm.searching -> Text("Buscando…", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.Center))
                items.isEmpty() -> EmptyState(if (searching) "Nada encontrado." else "Pasta vazia.")
                vm.grid -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(96.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items, key = { it.path }) { file ->
                        FileCell(file, file in vm.selection, imageLoader, { onItemClick(file) }, { vm.toggleSelect(file) })
                    }
                }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(items, key = { it.path }) { file ->
                        FileRow(
                            file = file,
                            selected = file in vm.selection,
                            imageLoader = imageLoader,
                            subtitle = if (searching) file.parent?.removePrefix(vm.root.path).orEmpty() else null,
                            onClick = { onItemClick(file) },
                            onLongClick = { vm.toggleSelect(file) },
                        )
                    }
                }
            }
        }

        BottomBar(vm, onRename = { prompt = Prompt.Rename(it) }, onConvert = { prompt = Prompt.Convert }, onDelete = { prompt = Prompt.ConfirmDelete })
        Spacer(Modifier.height(8.dp))
    }

    when (val p = prompt) {
        Prompt.NewFolder -> TextPromptDialog("Nova pasta", "", "CRIAR", { vm.newFolder(it); prompt = null }, { prompt = null })
        is Prompt.Rename -> TextPromptDialog("Renomear", p.file.name, "SALVAR", { vm.rename(p.file, it); prompt = null }, { prompt = null })
        Prompt.ConfirmDelete -> AlertDialog(
            onDismissRequest = { prompt = null },
            containerColor = UsagiColors.Surface,
            titleContentColor = UsagiColors.Silver,
            textContentColor = UsagiColors.Silver,
            title = { Text("Mover para a lixeira?") },
            text = { Text("${vm.selection.size} item(ns). Dá pra restaurar depois na lixeira.") },
            confirmButton = { TextButton({ vm.deleteSelection(); prompt = null }) { Text("APAGAR") } },
            dismissButton = { TextButton({ prompt = null }) { Text("CANCELAR") } },
        )
        Prompt.Convert -> ConvertDialog(
            count = vm.selection.count { FileKind.of(it) == FileKind.IMAGE },
            onConvert = { format, quality -> vm.convertSelectedImages(format, quality); prompt = null },
            onDismiss = { prompt = null },
        )
        null -> Unit
    }
}

@Composable
private fun SearchField(vm: FilesViewModel) {
    val palette = LocalUsagiPalette.current
    OutlinedTextField(
        value = vm.query,
        onValueChange = vm::onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Buscar nesta pasta e subpastas", color = UsagiColors.Silver.copy(alpha = 0.5f)) },
        keyboardOptions = KeyboardOptions.Default,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = UsagiColors.Silver,
            unfocusedTextColor = UsagiColors.Silver,
            focusedBorderColor = palette.glow,
            unfocusedBorderColor = palette.accent.copy(alpha = 0.5f),
            cursorColor = palette.glow,
        ),
    )
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(R.drawable.mascote_usaginoyami),
            contentDescription = null,
            modifier = Modifier.fillMaxHeight(0.7f).alpha(0.18f),
            contentScale = ContentScale.Fit,
        )
        Text(text, color = UsagiColors.Silver.copy(alpha = 0.8f), fontSize = 16.sp)
    }
}

@Composable
fun FileThumb(file: File, imageLoader: ImageLoader, modifier: Modifier = Modifier, emojiSize: Int = 24) {
    val kind = FileKind.of(file)
    val shape = RoundedCornerShape(10.dp)
    if (kind == FileKind.IMAGE || kind == FileKind.VIDEO) {
        AsyncImage(
            model = file,
            imageLoader = imageLoader,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape).background(UsagiColors.Surface),
        )
    } else {
        Box(modifier.clip(shape).background(UsagiColors.Surface), contentAlignment = Alignment.Center) {
            Text(kind.emoji, fontSize = emojiSize.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: File,
    selected: Boolean,
    imageLoader: ImageLoader,
    subtitle: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val palette = LocalUsagiPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, palette.accent, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FileThumb(file, imageLoader, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, color = UsagiColors.Silver, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val info = if (file.isDirectory) formatDate(file.lastModified()) else "${formatSize(file.length())} · ${formatDate(file.lastModified())}"
            Text(info, color = UsagiColors.Silver.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, color = palette.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) Text("✓", color = palette.glow, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCell(
    file: File,
    selected: Boolean,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val palette = LocalUsagiPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .clip(shape)
            .background(if (selected) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, palette.accent, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FileThumb(file, imageLoader, Modifier.fillMaxWidth().aspectRatio(1f), emojiSize = 36)
        Spacer(Modifier.height(4.dp))
        Text(
            file.name,
            color = UsagiColors.Silver,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BottomBar(
    vm: FilesViewModel,
    onRename: (File) -> Unit,
    onConvert: () -> Unit,
    onDelete: () -> Unit,
) {
    val clip = vm.clipboard
    if (vm.selection.isEmpty() && clip == null) return
    Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (vm.selection.isNotEmpty()) {
            Text("${vm.selection.size} ✓", color = UsagiColors.Silver, fontWeight = FontWeight.Bold)
            UsagiChip("COPIAR", { vm.copySelection(cut = false) })
            UsagiChip("MOVER", { vm.copySelection(cut = true) })
            UsagiChip("APAGAR", onDelete)
            if (vm.selection.size == 1) UsagiChip("RENOMEAR", { onRename(vm.selection.first()) })
            if (vm.selection.any { FileKind.of(it) == FileKind.IMAGE }) UsagiChip("CONVERTER", onConvert)
            UsagiChip("TUDO", { vm.selectAll() })
            UsagiChip("CANCELAR", { vm.clearSelection() })
        }
        if (clip != null) {
            UsagiChip("COLAR AQUI (${clip.files.size})", { vm.paste() })
            UsagiChip("LIMPAR", { vm.clearClipboard() })
        }
    }
}

@Composable
private fun TextPromptDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalUsagiPalette.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UsagiColors.Surface,
        titleContentColor = UsagiColors.Silver,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = UsagiColors.Silver,
                    unfocusedTextColor = UsagiColors.Silver,
                    focusedBorderColor = palette.glow,
                    unfocusedBorderColor = palette.accent.copy(alpha = 0.5f),
                    cursorColor = palette.glow,
                ),
            )
        },
        confirmButton = { TextButton({ onConfirm(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onDismiss) { Text("CANCELAR") } },
    )
}

@Composable
private fun ConvertDialog(count: Int, onConvert: (ImageConverter.Format, Int) -> Unit, onDismiss: () -> Unit) {
    var format by remember { mutableStateOf(ImageConverter.Format.JPG) }
    var quality by remember { mutableFloatStateOf(90f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UsagiColors.Surface,
        titleContentColor = UsagiColors.Silver,
        textContentColor = UsagiColors.Silver,
        title = { Text("Converter $count imagem(ns)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Os originais ficam como estão. A cópia convertida aparece na mesma pasta.", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageConverter.Format.entries.forEach { f ->
                        UsagiChip(if (f == format) "● ${f.label}" else f.label, { format = f })
                    }
                }
                if (format != ImageConverter.Format.PNG) {
                    Text("Qualidade: ${quality.toInt()}")
                    Slider(value = quality, onValueChange = { quality = it }, valueRange = 40f..100f)
                }
            }
        },
        confirmButton = { TextButton({ onConvert(format, quality.toInt()) }) { Text("CONVERTER") } },
        dismissButton = { TextButton(onDismiss) { Text("CANCELAR") } },
    )
}
