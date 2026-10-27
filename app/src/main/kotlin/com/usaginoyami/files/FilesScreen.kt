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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
    onShare: (List<File>) -> Unit,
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
        Column(Modifier.fillMaxSize().padding(pad)) {
            OpBar(vm)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (vm.screen) {
                    FilesViewModel.Screen.BROWSER -> BrowserScreen(vm, imageLoader, onCyclePalette, onOpenFile, onShare)
                    FilesViewModel.Screen.TRASH -> TrashScreen(vm)
                    FilesViewModel.Screen.DUPLICATES -> DuplicatesScreen(vm, imageLoader)
                    FilesViewModel.Screen.ANALYZER -> AnalyzerScreen(vm, imageLoader, onOpenFile)
                    FilesViewModel.Screen.RECENT -> RecentScreen(vm, imageLoader, onOpenFile)
                    FilesViewModel.Screen.VIEWER -> ViewerScreen(vm, imageLoader, onOpenFile)
                    FilesViewModel.Screen.ORGANIZER -> OrganizerScreen(vm)
                    FilesViewModel.Screen.CLEANUP -> CleanupScreen(vm)
                }
            }
        }
    }
}

/** Faixa no topo: progresso com CANCELAR numa operação longa, ou só uma barrinha nas rápidas. */
@Composable
private fun OpBar(vm: FilesViewModel) {
    val palette = LocalUsagiPalette.current
    val op = vm.op
    if (op != null) {
        Column(Modifier.fillMaxWidth().background(UsagiColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val percent = if (op.total > 0) " ${(op.done * 100 / op.total).toInt()}%" else ""
                val name = if (op.name.isNotEmpty()) " · ${op.name}" else ""
                Text(
                    text = op.label + percent + name,
                    color = UsagiColors.Silver,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                UsagiChip("CANCELAR", { vm.cancelOp() })
            }
            Spacer(Modifier.height(6.dp))
            if (op.total > 0) {
                LinearProgressIndicator(
                    progress = { (op.done.toFloat() / op.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = palette.glow,
                    trackColor = UsagiColors.Background,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = palette.glow,
                    trackColor = UsagiColors.Background,
                )
            }
        }
    } else if (vm.busy) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = palette.glow,
            trackColor = UsagiColors.Surface,
        )
    }
}

@Composable
private fun BrowserScreen(
    vm: FilesViewModel,
    imageLoader: ImageLoader,
    onCyclePalette: () -> Unit,
    onOpenFile: (File) -> Unit,
    onShare: (List<File>) -> Unit,
) {
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    var showFilters by remember { mutableStateOf(false) }
    val items = vm.searchResults ?: vm.entries
    val searching = vm.searchResults != null

    val onItemClick: (File) -> Unit = { file ->
        when {
            vm.selection.isNotEmpty() -> vm.toggleSelect(file)
            file.isDirectory -> vm.open(file)
            Viewable.kindOf(file) != null -> vm.openViewer(file, items)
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
        StorageLine(vm)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UsagiChip("↑ SUBIR", { vm.up() })
            UsagiChip(if (vm.grid) "LISTA" else "GRADE", { vm.toggleGrid() })
            UsagiChip("ORDEM: ${vm.sortBy.label}", { vm.cycleSort() })
            UsagiChip(if (vm.ascending) "↑ CRESC." else "↓ DECR.", { vm.toggleAscending() })
            UsagiChip(if (vm.showHidden) "OCULTOS: SIM" else "OCULTOS: NÃO", { vm.toggleHidden() })
            UsagiChip("+ PASTA", { prompt = Prompt.NewFolder })
            UsagiChip(if (vm.currentDir in vm.favorites) "★ FAVORITA" else "☆ FAVORITAR", { vm.toggleFavoriteCurrent() })
            MoreMenu(vm, onCyclePalette)
        }
        if (vm.shortcuts.isNotEmpty() || vm.favorites.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UsagiChip("🏠 INTERNO", { vm.open(vm.root) })
                vm.favorites.forEach { dir -> UsagiChip("★ ${dir.name.uppercase()}", { vm.open(dir) }) }
                vm.shortcuts.forEach { (label, dir) -> UsagiChip(label.uppercase(), { vm.open(dir) }) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(vm, Modifier.weight(1f))
            UsagiChip(if (showFilters || vm.filterActive) "FILTROS ▲" else "FILTROS ▼", { showFilters = !showFilters })
        }
        if (showFilters || vm.filterActive) {
            Spacer(Modifier.height(8.dp))
            FilterRow(vm)
        }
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

        BottomBar(
            vm,
            onRename = { prompt = Prompt.Rename(it) },
            onConvert = { prompt = Prompt.Convert },
            onDelete = { prompt = Prompt.ConfirmDelete },
            onShare = { onShare(vm.selection.filter { it.isFile }) },
            onDetails = { vm.showDetails() },
        )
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

    vm.details?.let { info -> DetailsDialog(info, vm.root) { vm.dismissDetails() } }
}

@Composable
private fun StorageLine(vm: FilesViewModel) {
    if (vm.storageTotal <= 0L) return
    val palette = LocalUsagiPalette.current
    val used = (vm.storageTotal - vm.storageFree).coerceAtLeast(0L)
    Column {
        Spacer(Modifier.height(4.dp))
        Text(
            "Livre ${formatSize(vm.storageFree)} de ${formatSize(vm.storageTotal)}",
            color = UsagiColors.Silver.copy(alpha = 0.6f),
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { (used.toFloat() / vm.storageTotal).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = palette.accent,
            trackColor = UsagiColors.Surface,
        )
    }
}

@Composable
private fun MoreMenu(vm: FilesViewModel, onCyclePalette: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        UsagiChip("☰ MAIS", { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("🕘 Recentes") }, onClick = { open = false; vm.openRecent() })
            DropdownMenuItem(text = { Text("🧹 Limpeza rápida") }, onClick = { open = false; vm.openCleanup() })
            DropdownMenuItem(text = { Text("🗂 Organizador") }, onClick = { open = false; vm.openOrganizer() })
            DropdownMenuItem(text = { Text("📊 Analisar espaço") }, onClick = { open = false; vm.openAnalyzer() })
            DropdownMenuItem(text = { Text("👯 Duplicados") }, onClick = { open = false; vm.openDuplicates() })
            DropdownMenuItem(text = { Text("🗑 Lixeira") }, onClick = { open = false; vm.openTrash() })
            DropdownMenuItem(text = { Text("🎨 Trocar tema") }, onClick = { open = false; onCyclePalette() })
        }
    }
}

fun dayLabel(days: Int): String = when (days) {
    0 -> "QUALQUER"
    1 -> "ÚLTIMAS 24 H"
    365 -> "ÚLTIMO ANO"
    else -> "ÚLTIMOS $days DIAS"
}

@Composable
private fun FilterRow(vm: FilesViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UsagiChip("TIPO: ${vm.filterKind?.label ?: "TODOS"}", { vm.cycleFilterKind() })
        UsagiChip(
            "TAMANHO: " + (if (vm.filterMinSize > 0) "≥ " + formatSize(vm.filterMinSize) else "QUALQUER"),
            { vm.cycleFilterSize() },
        )
        UsagiChip("DATA: ${dayLabel(vm.filterDays)}", { vm.cycleFilterDays() })
        if (vm.filterActive) UsagiChip("LIMPAR", { vm.clearFilters() })
    }
}

@Composable
private fun SearchField(vm: FilesViewModel, modifier: Modifier = Modifier) {
    val palette = LocalUsagiPalette.current
    OutlinedTextField(
        value = vm.query,
        onValueChange = vm::onQueryChange,
        modifier = modifier,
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
internal fun FileRow(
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
    onShare: () -> Unit,
    onDetails: () -> Unit,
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
            if (vm.selection.any { it.isFile }) UsagiChip("COMPARTILHAR", onShare)
            UsagiChip("DETALHES", onDetails)
            UsagiChip("ZIP", { vm.zipSelection() })
            val single = vm.selection.singleOrNull()
            if (single != null && single.isFile && single.extension.equals("zip", ignoreCase = true)) {
                UsagiChip("EXTRAIR", { vm.unzipSelected() })
            }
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
private fun DetailLine(label: String, value: String) {
    Column {
        Text(label.uppercase(), color = LocalUsagiPalette.current.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(value, color = UsagiColors.Silver, fontSize = 14.sp)
    }
}

@Composable
private fun DetailsDialog(info: DetailsInfo, root: File, onDismiss: () -> Unit) {
    val single = info.items.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UsagiColors.Surface,
        titleContentColor = UsagiColors.Silver,
        textContentColor = UsagiColors.Silver,
        title = { Text(if (single != null || info.loading) "Detalhes" else "${info.items.size} itens") },
        text = {
            if (info.loading) {
                Text("Calculando…")
            } else if (single != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailLine("Nome", single.file.name)
                    DetailLine("Local", single.file.parent?.removePrefix(root.path).orEmpty().ifEmpty { "/" })
                    DetailLine("Tipo", if (single.isDir) "📁 Pasta" else FileKind.of(single.file).emoji + " " + single.file.extension.uppercase().ifEmpty { "arquivo" })
                    DetailLine("Tamanho", "${formatSize(single.size)} · ${single.size} bytes")
                    if (single.isDir) DetailLine("Conteúdo", "${single.files} arquivo(s), ${single.folders} pasta(s)")
                    info.imageSize?.let { DetailLine("Dimensões", it) }
                    DetailLine("Modificado", formatDate(single.modified))
                    DetailLine("Permissão", if (single.canWrite) "leitura e escrita" else "somente leitura")
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailLine("Tamanho total", formatSize(info.items.sumOf { it.size }))
                    DetailLine(
                        "Conteúdo",
                        "${info.items.sumOf { it.files }} arquivo(s), ${info.items.sumOf { it.folders }} pasta(s) dentro dos itens",
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("FECHAR") } },
    )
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
