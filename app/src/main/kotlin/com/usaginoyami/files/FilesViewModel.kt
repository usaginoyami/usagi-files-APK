package com.usaginoyami.files

import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Clip(val files: List<File>, val cut: Boolean)

class FilesViewModel : ViewModel() {

    enum class Screen { BROWSER, TRASH, DUPLICATES }

    val root: File = Environment.getExternalStorageDirectory()
    private val trash = Trash(File(root, ".UsagiTrash"))

    var screen by mutableStateOf(Screen.BROWSER); private set
    var currentDir by mutableStateOf(root); private set
    var entries by mutableStateOf<List<File>>(emptyList()); private set
    var selection by mutableStateOf<Set<File>>(emptySet()); private set
    var clipboard by mutableStateOf<Clip?>(null); private set

    var grid by mutableStateOf(false); private set
    var sortBy by mutableStateOf(SortBy.NAME); private set
    var showHidden by mutableStateOf(false); private set

    var query by mutableStateOf(""); private set
    var searchResults by mutableStateOf<List<File>?>(null); private set
    var searching by mutableStateOf(false); private set

    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null); private set

    var trashItems by mutableStateOf<List<Trash.Item>>(emptyList()); private set

    var dupGroups by mutableStateOf<List<DuplicateFinder.Group>>(emptyList()); private set
    var dupSelected by mutableStateOf<Set<File>>(emptySet()); private set
    var dupScanning by mutableStateOf(false); private set
    var dupScanned by mutableStateOf(false); private set
    var dupProgress by mutableStateOf(0); private set

    private var searchJob: Job? = null
    private var dupJob: Job? = null

    val canGoBack: Boolean
        get() = screen != Screen.BROWSER || selection.isNotEmpty() || query.isNotEmpty() || currentDir != root

    fun consumeMessage() {
        message = null
    }

    // ---------- navegação ----------

    fun refresh() {
        entries = FileOps.list(currentDir, showHidden, sortBy)
    }

    fun open(dir: File) {
        currentDir = dir
        clearSearch()
        selection = emptySet()
        refresh()
    }

    fun up() {
        if (currentDir != root) currentDir.parentFile?.let { open(it) }
    }

    fun back() {
        when {
            screen != Screen.BROWSER -> screen = Screen.BROWSER
            selection.isNotEmpty() -> selection = emptySet()
            query.isNotEmpty() -> clearSearch()
            else -> up()
        }
    }

    fun toggleGrid() {
        grid = !grid
    }

    fun cycleSort() {
        sortBy = sortBy.next()
        refresh()
    }

    fun toggleHidden() {
        showHidden = !showHidden
        refresh()
    }

    // ---------- busca ----------

    fun onQueryChange(q: String) {
        query = q
        searchJob?.cancel()
        if (q.isBlank()) {
            searchResults = null
            searching = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            searching = true
            val dir = currentDir
            val hidden = showHidden
            val found = withContext(Dispatchers.IO) {
                FileOps.search(dir, q, showHidden = hidden, isCancelled = { !isActive })
            }
            searchResults = found
            searching = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        query = ""
        searchResults = null
        searching = false
    }

    // ---------- seleção e área de transferência ----------

    fun toggleSelect(file: File) {
        selection = if (file in selection) selection - file else selection + file
    }

    fun selectAll() {
        selection = (searchResults ?: entries).toSet()
    }

    fun clearSelection() {
        selection = emptySet()
    }

    fun copySelection(cut: Boolean) {
        clipboard = Clip(selection.toList(), cut)
        selection = emptySet()
        message = if (cut) "Pronto pra mover. Abra a pasta de destino e toque em COLAR." else "Copiado. Abra a pasta de destino e toque em COLAR."
    }

    fun clearClipboard() {
        clipboard = null
    }

    fun paste() {
        val clip = clipboard ?: return
        val dest = currentDir
        if (clip.cut) clipboard = null
        runIo(if (clip.cut) "Movido" else "Copiado") {
            clip.files.forEach { if (clip.cut) FileOps.move(it, dest) else FileOps.copy(it, dest) }
        }
    }

    // ---------- operações ----------

    fun deleteSelection() {
        val files = selection.toList()
        selection = emptySet()
        runIo(if (files.size == 1) "1 item na lixeira" else "${files.size} itens na lixeira") {
            files.forEach { trash.moveToTrash(it) }
        }
    }

    fun rename(file: File, newName: String) {
        selection = emptySet()
        runIo("Renomeado") { FileOps.rename(file, newName) }
    }

    fun newFolder(name: String) {
        runIo("Pasta criada") { FileOps.createFolder(currentDir, name) }
    }

    fun convertSelectedImages(format: ImageConverter.Format, quality: Int) {
        val images = selection.filter { FileKind.of(it) == FileKind.IMAGE }
        selection = emptySet()
        runIo("${images.size} convertida(s) para ${format.label}") {
            images.forEach { ImageConverter.convert(it, format, quality) }
        }
    }

    // ---------- lixeira ----------

    fun openTrash() {
        screen = Screen.TRASH
        refreshTrash()
    }

    fun refreshTrash() {
        viewModelScope.launch {
            trashItems = withContext(Dispatchers.IO) { trash.list() }
        }
    }

    fun restore(item: Trash.Item) {
        runIo("Restaurado") { trash.restore(item) }
    }

    fun deleteForever(item: Trash.Item) {
        runIo("Apagado de vez") { trash.deleteForever(item) }
    }

    fun emptyTrash() {
        runIo("Lixeira esvaziada") { trash.empty() }
    }

    // ---------- duplicados ----------

    fun openDuplicates() {
        screen = Screen.DUPLICATES
    }

    fun scanDuplicates() {
        if (dupScanning) return
        dupScanning = true
        dupScanned = false
        dupProgress = 0
        dupGroups = emptyList()
        dupSelected = emptySet()
        dupJob = viewModelScope.launch {
            val groups = withContext(Dispatchers.IO) {
                DuplicateFinder.find(
                    root = root,
                    skipDir = { it.name.startsWith(".") },
                    isCancelled = { !isActive },
                    onProgress = { dupProgress = it },
                )
            }
            dupGroups = groups
            dupScanning = false
            dupScanned = true
        }
    }

    fun cancelScan() {
        dupJob?.cancel()
        dupScanning = false
    }

    fun toggleDup(file: File) {
        dupSelected = if (file in dupSelected) dupSelected - file else dupSelected + file
    }

    /** Em cada grupo mantém o mais antigo e marca o resto. */
    fun selectExtras() {
        dupSelected = dupGroups.flatMap { it.files.drop(1) }.toSet()
    }

    fun clearDupSelection() {
        dupSelected = emptySet()
    }

    fun trashSelectedDuplicates() {
        val files = dupSelected.toList()
        dupSelected = emptySet()
        viewModelScope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { files.forEach { trash.moveToTrash(it) } } }
            busy = false
            result.onFailure { message = "Erro: ${it.message}" }
                .onSuccess { message = "${files.size} duplicado(s) na lixeira" }
            val gone = files.toSet()
            dupGroups = dupGroups
                .map { g -> DuplicateFinder.Group(g.size, g.files.filterNot { it in gone }) }
                .filter { it.files.size >= 2 }
            refresh()
        }
    }

    // ---------- util ----------

    private fun runIo(okMessage: String? = null, work: () -> Unit) {
        viewModelScope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching(work) }
            busy = false
            result.onFailure { message = "Erro: ${it.message}" }
                .onSuccess { okMessage?.let { m -> message = m } }
            refresh()
            if (screen == Screen.TRASH) refreshTrash()
        }
    }
}
