package com.usaginoyami.files

import android.app.Application
import android.graphics.BitmapFactory
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

data class Clip(val files: List<File>, val cut: Boolean)

/** Operação longa em andamento (copiar, mover, compactar…). [done]/[total] ficam na unidade da operação. */
data class OpState(val label: String, val done: Long, val total: Long, val name: String)

/** Resultado da janela "Detalhes". */
data class DetailsInfo(val items: List<Details>, val loading: Boolean, val imageSize: String? = null)

class FilesViewModel(app: Application) : AndroidViewModel(app) {

    enum class Screen { BROWSER, TRASH, DUPLICATES, ANALYZER, RECENT, VIEWER, ORGANIZER, CLEANUP }

    companion object {
        val KIND_STEPS: List<FileKind?> = listOf(
            null, FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOC, FileKind.ARCHIVE, FileKind.APK, FileKind.FOLDER,
        )
        val SIZE_STEPS = listOf(0L, 1L shl 20, 10L shl 20, 100L shl 20)
        val DAY_STEPS = listOf(0, 1, 7, 30, 365)
        val TRASH_DAY_STEPS = listOf(7, 30, 90, 0)
        val DUP_SIZE_STEPS = listOf(1L, 100L shl 10, 1L shl 20, 10L shl 20)
        val RECENT_DAY_STEPS = listOf(1, 3, 7, 30)

        val SIM_DISTANCE_STEPS = listOf(4, 8, 12)

        /** Para a comparação de imagens parecidas não ficar lenta demais, vale só as mais recentes. */
        private const val MAX_SIMILAR = 8000

        private const val DAY_MS = 86_400_000L

        private val SHORTCUTS = listOf(
            "Download" to "Download",
            "DCIM" to "DCIM",
            "Fotos" to "Pictures",
            "Prints" to "Pictures/Screenshots",
            "Vídeos" to "Movies",
            "Música" to "Music",
            "Docs" to "Documents",
            "WhatsApp" to "Android/media/com.whatsapp/WhatsApp/Media",
        )
    }

    private val prefs = Prefs(app)

    val root: File = Environment.getExternalStorageDirectory()
    private val trash = Trash(File(root, ".UsagiTrash"))

    var screen by mutableStateOf(Screen.BROWSER); private set
    var currentDir by mutableStateOf(root); private set
    var entries by mutableStateOf<List<File>>(emptyList()); private set
    var selection by mutableStateOf<Set<File>>(emptySet()); private set
    var clipboard by mutableStateOf<Clip?>(null); private set

    var paletteIndex by mutableIntStateOf(prefs.paletteIndex); private set
    var grid by mutableStateOf(prefs.grid); private set
    var sortBy by mutableStateOf(SortBy.entries.getOrElse(prefs.sortOrdinal) { SortBy.NAME }); private set
    var ascending by mutableStateOf(prefs.ascending); private set
    var showHidden by mutableStateOf(prefs.showHidden); private set

    var storageFree by mutableLongStateOf(0L); private set
    var storageTotal by mutableLongStateOf(0L); private set
    var favorites by mutableStateOf<List<File>>(emptyList()); private set
    var shortcuts by mutableStateOf<List<Pair<String, File>>>(emptyList()); private set

    // busca + filtros
    var query by mutableStateOf(""); private set
    var filterKind by mutableStateOf<FileKind?>(null); private set
    var filterMinSize by mutableLongStateOf(0L); private set
    var filterDays by mutableIntStateOf(0); private set
    var searchResults by mutableStateOf<List<File>?>(null); private set
    var searching by mutableStateOf(false); private set

    // operações longas
    var busy by mutableStateOf(false); private set
    var op by mutableStateOf<OpState?>(null); private set
    var message by mutableStateOf<String?>(null); private set

    var details by mutableStateOf<DetailsInfo?>(null); private set

    // lixeira
    var trashItems by mutableStateOf<List<Trash.Item>>(emptyList()); private set
    var trashDays by mutableIntStateOf(prefs.trashDays); private set

    // duplicados
    var dupGroups by mutableStateOf<List<DuplicateFinder.Group>>(emptyList()); private set
    var dupSelected by mutableStateOf<Set<File>>(emptySet()); private set
    var dupScanning by mutableStateOf(false); private set
    var dupScanned by mutableStateOf(false); private set
    var dupProgress by mutableIntStateOf(0); private set
    var dupScope by mutableStateOf<File?>(null); private set
    var dupMinSize by mutableLongStateOf(prefs.dupMinSize); private set

    // analisador de espaço
    var analysis by mutableStateOf<SpaceAnalyzer.Report?>(null); private set
    var analyzing by mutableStateOf(false); private set
    var analyzeSeen by mutableIntStateOf(0); private set
    var analyzerDir by mutableStateOf(root); private set
    var analyzerTab by mutableIntStateOf(0); private set
    var bigFiles by mutableStateOf<List<Pair<File, Long>>>(emptyList()); private set
    var analysisStale by mutableStateOf(false); private set

    // imagens parecidas (aba dentro de Duplicados)
    var dupMode by mutableIntStateOf(0); private set
    var simGroups by mutableStateOf<List<List<File>>>(emptyList()); private set
    var simScanning by mutableStateOf(false); private set
    var simScanned by mutableStateOf(false); private set
    var simProgress by mutableIntStateOf(0); private set
    var simTotal by mutableIntStateOf(0); private set
    var simDistance by mutableIntStateOf(8); private set

    // visualizador
    var viewerFiles by mutableStateOf<List<File>>(emptyList()); private set
    var viewerIndex by mutableIntStateOf(0); private set

    // organizador
    var rules by mutableStateOf(Organizer.decode(prefs.organizeRules)); private set
    var organizePlan by mutableStateOf<Organizer.Plan?>(null); private set
    var organizePlanning by mutableStateOf(false); private set

    // limpeza rápida
    var cleanup by mutableStateOf<Map<Cleanup.Category, Cleanup.Found>?>(null); private set
    var cleanupScanning by mutableStateOf(false); private set
    var cleanupSeen by mutableIntStateOf(0); private set
    var cleanupSelected by mutableStateOf<Set<Cleanup.Category>>(emptySet()); private set
    var cleanupForever by mutableStateOf(false); private set

    // recentes
    var recentDays by mutableIntStateOf(3); private set
    var recentItems by mutableStateOf<List<File>>(emptyList()); private set
    var recentLoading by mutableStateOf(false); private set

    private var searchJob: Job? = null
    private var dupJob: Job? = null
    private var analyzeJob: Job? = null
    private var recentJob: Job? = null
    private var detailsJob: Job? = null
    private var simJob: Job? = null
    private var cleanupJob: Job? = null
    private var simHashed: List<Pair<File, Long>> = emptyList()
    private val hashCache = HashMap<String, Long>()

    @Volatile
    private var cancelRequested = false
    private var started = false

    val filterActive: Boolean
        get() = filterKind != null || filterMinSize > 0 || filterDays > 0

    val searchActive: Boolean
        get() = query.isNotBlank() || filterActive

    val canGoBack: Boolean
        get() = screen != Screen.BROWSER || selection.isNotEmpty() || searchActive || currentDir != root

    fun consumeMessage() {
        message = null
    }

    /** Chamado quando o app está na tela e com a permissão de arquivos concedida. */
    fun onPermissionGranted() {
        refresh()
        if (!started) {
            started = true
            autoPurgeTrash()
        }
    }

    // ---------- navegação ----------

    fun refresh() {
        entries = FileOps.list(currentDir, showHidden, sortBy, ascending)
        storageFree = root.usableSpace
        storageTotal = root.totalSpace
        loadFavorites()
        shortcuts = SHORTCUTS.map { (label, path) -> label to File(root, path) }.filter { it.second.isDirectory }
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
            screen == Screen.ANALYZER && analyzerDir != root -> analyzerUp()
            screen != Screen.BROWSER -> screen = Screen.BROWSER
            selection.isNotEmpty() -> selection = emptySet()
            searchActive -> clearSearch()
            else -> up()
        }
    }

    /** Fecha qualquer tela extra e abre [dir] no navegador. */
    fun showInBrowser(dir: File) {
        screen = Screen.BROWSER
        open(dir)
    }

    fun toggleGrid() {
        grid = !grid
        prefs.grid = grid
    }

    fun cycleSort() {
        sortBy = sortBy.next()
        prefs.sortOrdinal = sortBy.ordinal
        refresh()
    }

    fun toggleAscending() {
        ascending = !ascending
        prefs.ascending = ascending
        refresh()
    }

    fun toggleHidden() {
        showHidden = !showHidden
        prefs.showHidden = showHidden
        refresh()
    }

    fun cyclePalette() {
        paletteIndex = (paletteIndex + 1) % com.usaginoyami.theme.UsagiPalettes.all.size
        prefs.paletteIndex = paletteIndex
    }

    // ---------- favoritos ----------

    private fun loadFavorites() {
        favorites = prefs.favorites.map { File(it) }.filter { it.isDirectory }
    }

    fun toggleFavoriteCurrent() {
        if (currentDir == root) {
            message = "A raiz já tem o atalho INTERNO"
            return
        }
        val path = currentDir.path
        val raw = prefs.favorites
        prefs.favorites = if (path in raw) raw - path else raw + path
        loadFavorites()
    }

    // ---------- busca ----------

    fun onQueryChange(q: String) {
        query = q
        triggerSearch(debounceMs = 300)
    }

    fun cycleFilterKind() {
        filterKind = KIND_STEPS[(KIND_STEPS.indexOf(filterKind) + 1) % KIND_STEPS.size]
        triggerSearch(0)
    }

    fun cycleFilterSize() {
        filterMinSize = SIZE_STEPS[(SIZE_STEPS.indexOf(filterMinSize) + 1) % SIZE_STEPS.size]
        triggerSearch(0)
    }

    fun cycleFilterDays() {
        filterDays = DAY_STEPS[(DAY_STEPS.indexOf(filterDays) + 1) % DAY_STEPS.size]
        triggerSearch(0)
    }

    fun clearFilters() {
        filterKind = null
        filterMinSize = 0L
        filterDays = 0
        triggerSearch(0)
    }

    private fun triggerSearch(debounceMs: Long) {
        searchJob?.cancel()
        if (!searchActive) {
            searchResults = null
            searching = false
            return
        }
        searchJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            searching = true
            val dir = currentDir
            val hidden = showHidden
            val q = query
            val filter = SearchFilter(
                kind = filterKind,
                minSize = filterMinSize,
                modifiedAfter = if (filterDays > 0) System.currentTimeMillis() - filterDays * DAY_MS else 0L,
            )
            val found = withContext(Dispatchers.IO) {
                FileOps.search(dir, q, showHidden = hidden, filter = filter, isCancelled = { !isActive })
            }
            searchResults = found
            searching = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        query = ""
        filterKind = null
        filterMinSize = 0L
        filterDays = 0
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
        if (busy) {
            message = "Aguarde a operação atual terminar"
            return
        }
        if (clip.cut) clipboard = null
        runOp(if (clip.cut) "Movendo" else "Copiando", if (clip.cut) "Movido" else "Copiado") { p ->
            val sizes = clip.files.map { FileOps.sizeOf(it) }
            p.total = sizes.sum()
            var cumulative = 0L
            clip.files.forEachIndexed { i, f ->
                if (clip.cut) FileOps.move(f, dest, p) else FileOps.copy(f, dest, p)
                cumulative += sizes[i]
                p.advanceTo(cumulative, f.name)
            }
        }
    }

    // ---------- operações ----------

    fun cancelOp() {
        cancelRequested = true
    }

    fun deleteSelection() {
        val files = selection.toList()
        selection = emptySet()
        runOp("Apagando", if (files.size == 1) "1 item na lixeira" else "${files.size} itens na lixeira") { p ->
            p.total = files.size.toLong()
            files.forEachIndexed { i, f ->
                p.check()
                trash.moveToTrash(f)
                p.advanceTo(i + 1L, f.name)
            }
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
        runOp("Convertendo", "${images.size} convertida(s) para ${format.label}") { p ->
            p.total = images.size.toLong()
            images.forEachIndexed { i, f ->
                p.check()
                ImageConverter.convert(f, format, quality)
                p.advanceTo(i + 1L, f.name)
            }
        }
    }

    fun zipSelection() {
        val files = selection.toList()
        selection = emptySet()
        val dir = currentDir
        val fallback = if (dir == root) "Arquivos" else dir.name
        runOp("Compactando", "ZIP criado") { p ->
            p.total = files.sumOf { FileOps.sizeOf(it) }
            val target = FileOps.uniqueTarget(dir, ZipOps.defaultName(files, fallback))
            ZipOps.zip(files, target, p)
        }
    }

    fun unzipSelected() {
        val zip = selection.singleOrNull() ?: return
        selection = emptySet()
        runOp("Extraindo", "Extraído numa pasta ao lado do ZIP") { p -> ZipOps.unzip(zip, p) }
    }

    // ---------- detalhes ----------

    fun showDetails() {
        val files = selection.toList()
        if (files.isEmpty()) return
        detailsJob?.cancel()
        details = DetailsInfo(emptyList(), loading = true)
        detailsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val items = files.map { FileOps.describe(it, isCancelled = { !isActive }) }
                val imageSize = files.singleOrNull()?.takeIf { FileKind.of(it) == FileKind.IMAGE }?.let { imageSizeOf(it) }
                DetailsInfo(items, loading = false, imageSize = imageSize)
            }
            details = result
        }
    }

    fun dismissDetails() {
        detailsJob?.cancel()
        details = null
    }

    private fun imageSizeOf(file: File): String? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return if (o.outWidth > 0 && o.outHeight > 0) "${o.outWidth} × ${o.outHeight}" else null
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
        runOp("Esvaziando a lixeira", "Lixeira esvaziada") { p ->
            val items = trash.list()
            p.total = items.size.toLong()
            items.forEachIndexed { i, item ->
                p.check()
                trash.deleteForever(item)
                p.advanceTo(i + 1L, item.name)
            }
        }
    }

    fun cycleTrashDays() {
        trashDays = TRASH_DAY_STEPS[(TRASH_DAY_STEPS.indexOf(trashDays) + 1) % TRASH_DAY_STEPS.size]
        prefs.trashDays = trashDays
        autoPurgeTrash()
    }

    /** Apaga de vez o que passou do prazo da lixeira (se o prazo não for "nunca"). */
    private fun autoPurgeTrash() {
        val days = trashDays
        if (days <= 0) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { runCatching { trash.purgeOlderThan(days) }.getOrDefault(0) }
            if (removed > 0) {
                message = "$removed item(ns) antigo(s) saíram da lixeira"
                if (screen == Screen.TRASH) refreshTrash()
            }
        }
    }

    // ---------- duplicados ----------

    fun openDuplicates() {
        screen = Screen.DUPLICATES
    }

    fun toggleDupScope() {
        if (dupScanning) return
        if (dupScope == null) {
            if (currentDir == root) {
                message = "Abra uma pasta no navegador antes, para escanear só ela"
                return
            }
            dupScope = currentDir
        } else {
            dupScope = null
        }
        resetDupResults()
    }

    fun cycleDupMinSize() {
        if (dupScanning) return
        dupMinSize = DUP_SIZE_STEPS[(DUP_SIZE_STEPS.indexOf(dupMinSize) + 1) % DUP_SIZE_STEPS.size]
        prefs.dupMinSize = dupMinSize
        resetDupResults()
    }

    private fun resetDupResults() {
        dupGroups = emptyList()
        dupSelected = emptySet()
        dupScanned = false
        simGroups = emptyList()
        simScanned = false
    }

    fun selectDupMode(mode: Int) {
        if (dupScanning || simScanning || mode == dupMode) return
        dupMode = mode
        dupSelected = emptySet()
    }

    fun cycleSimDistance() {
        if (simScanning) return
        simDistance = SIM_DISTANCE_STEPS[(SIM_DISTANCE_STEPS.indexOf(simDistance) + 1) % SIM_DISTANCE_STEPS.size]
        if (simScanned) {
            val hashed = simHashed
            val distance = simDistance
            dupSelected = emptySet()
            viewModelScope.launch {
                simGroups = withContext(Dispatchers.IO) { SimilarImages.cluster(hashed, distance) }
            }
        }
    }

    fun scanSimilar() {
        if (simScanning) return
        val scope = dupScope ?: root
        val minSize = dupMinSize
        val distance = simDistance
        simScanning = true
        simScanned = false
        simProgress = 0
        simTotal = 0
        simGroups = emptyList()
        dupSelected = emptySet()
        simJob = viewModelScope.launch {
            val hashed = withContext(Dispatchers.IO) {
                val images = ArrayList<File>()
                val walk = scope.walkTopDown().onEnter {
                    it == scope || (!it.name.startsWith(".") && !it.isLink() && !(it.parentFile == root && it.name == "Android"))
                }
                for (f in walk) {
                    if (!isActive) return@withContext emptyList<Pair<File, Long>>()
                    if (f.isFile && FileKind.of(f) == FileKind.IMAGE && f.length() >= minSize) images.add(f)
                }
                val chosen = images.sortedByDescending { it.lastModified() }.take(MAX_SIMILAR)
                simTotal = chosen.size
                val out = ArrayList<Pair<File, Long>>()
                chosen.forEachIndexed { i, f ->
                    if (!isActive) return@withContext emptyList<Pair<File, Long>>()
                    val key = f.path + "|" + f.length() + "|" + f.lastModified()
                    val h = hashCache[key] ?: ImageHasher.dHash(f)?.also { hashCache[key] = it }
                    if (h != null) out.add(f to h)
                    simProgress = i + 1
                }
                out
            }
            simHashed = hashed
            simGroups = withContext(Dispatchers.IO) { SimilarImages.cluster(hashed, distance) }
            simScanning = false
            simScanned = true
        }
    }

    // ---------- visualizador ----------

    fun openViewer(file: File, siblings: List<File>) {
        val list = Viewable.playlist(siblings)
        val index = list.indexOf(file)
        if (index < 0) return
        viewerFiles = list
        viewerIndex = index
        screen = Screen.VIEWER
    }

    fun onViewerPage(index: Int) {
        viewerIndex = index
    }

    // ---------- organizador ----------

    fun openOrganizer() {
        screen = Screen.ORGANIZER
    }

    /** A origem da regra é a pasta que está aberta no navegador. */
    fun addRule(kind: FileKind?, days: Int, nameContains: String, dest: String) {
        val rule = OrganizeRule(UUID.randomUUID().toString(), currentDir.path, kind, days, nameContains.trim(), dest.trim())
        try {
            Organizer.resolveDest(root, currentDir, rule.dest)
        } catch (e: IOException) {
            message = e.message
            return
        }
        rules = rules + rule
        prefs.organizeRules = Organizer.encode(rules)
        message = "Regra criada"
    }

    fun deleteRule(rule: OrganizeRule) {
        rules = rules.filterNot { it.id == rule.id }
        prefs.organizeRules = Organizer.encode(rules)
    }

    fun previewRule(rule: OrganizeRule) {
        if (organizePlanning) return
        organizePlanning = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Organizer.plan(rule, root, isCancelled = { !isActive }) }
            }
            organizePlanning = false
            result.onSuccess { organizePlan = it }
                .onFailure { message = "Erro: ${it.message}" }
        }
    }

    fun dismissPlan() {
        organizePlan = null
    }

    fun runPlan() {
        val plan = organizePlan ?: return
        organizePlan = null
        runOp("Organizando", null) { p ->
            val n = Organizer.apply(plan, p)
            message = "$n arquivo(s) movido(s) para ${plan.destDir.name}"
        }
    }

    // ---------- limpeza rápida ----------

    fun openCleanup() {
        screen = Screen.CLEANUP
        if (cleanup == null && !cleanupScanning) scanCleanup()
    }

    fun scanCleanup() {
        if (cleanupScanning) return
        cleanupScanning = true
        cleanupSeen = 0
        cleanupSelected = emptySet()
        cleanupJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                Cleanup.scan(root, isCancelled = { !isActive }, onProgress = { cleanupSeen = it })
            }
            cleanup = result
            // Já vem marcado o que quase nunca faz falta (APKs ficam por sua conta).
            cleanupSelected = result
                ?.filter { it.value.items.isNotEmpty() && it.key != Cleanup.Category.APK }
                ?.keys.orEmpty()
            cleanupScanning = false
        }
    }

    fun cancelCleanupScan() {
        cleanupJob?.cancel()
        cleanupScanning = false
    }

    fun toggleCleanupCategory(category: Cleanup.Category) {
        cleanupSelected = if (category in cleanupSelected) cleanupSelected - category else cleanupSelected + category
    }

    fun toggleCleanupForever() {
        cleanupForever = !cleanupForever
    }

    fun runCleanup() {
        val found = cleanup ?: return
        val chosen = cleanupSelected.flatMap { found.getValue(it).items }
        if (chosen.isEmpty()) return
        val bytes = cleanupSelected.sumOf { found.getValue(it).bytes }
        val forever = cleanupForever
        runOp("Limpando", null, afterwards = {
            cleanup = null
            cleanupSelected = emptySet()
            scanCleanup()
        }) { p ->
            p.total = chosen.size.toLong()
            chosen.forEachIndexed { i, f ->
                p.check()
                if (f.exists()) {
                    if (forever) {
                        if (!f.deleteRecursively()) throw IOException("Não consegui apagar ${f.name}")
                    } else {
                        trash.moveToTrash(f)
                    }
                }
                p.advanceTo(i + 1L, f.name)
            }
            message = if (forever) {
                "Liberados ${formatSize(bytes)}"
            } else {
                "${chosen.size} item(ns) na lixeira (${formatSize(bytes)}). Esvazie a lixeira para liberar o espaço"
            }
        }
    }

    fun scanDuplicates() {
        if (dupScanning) return
        val scope = dupScope ?: root
        val minSize = dupMinSize
        dupScanning = true
        dupScanned = false
        dupProgress = 0
        dupGroups = emptyList()
        dupSelected = emptySet()
        dupJob = viewModelScope.launch {
            val groups = withContext(Dispatchers.IO) {
                DuplicateFinder.find(
                    root = scope,
                    minSize = minSize,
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
        simJob?.cancel()
        simScanning = false
    }

    fun toggleDup(file: File) {
        dupSelected = if (file in dupSelected) dupSelected - file else dupSelected + file
    }

    /** Em cada grupo mantém o mais antigo e marca o resto. */
    fun selectExtras() {
        dupSelected = if (dupMode == 1) {
            // Nas parecidas, o primeiro de cada grupo é a maior imagem: ela fica.
            simGroups.flatMap { it.drop(1) }.toSet()
        } else {
            dupGroups.flatMap { it.files.drop(1) }.toSet()
        }
    }

    fun clearDupSelection() {
        dupSelected = emptySet()
    }

    fun trashSelectedDuplicates() {
        val files = dupSelected.toList()
        dupSelected = emptySet()
        runOp("Movendo para a lixeira", "${files.size} duplicado(s) na lixeira", afterwards = {
            // Funciona também se parte falhou: some da lista só quem realmente saiu do lugar.
            dupGroups = dupGroups
                .map { g -> DuplicateFinder.Group(g.size, g.files.filter { it.exists() }) }
                .filter { it.files.size >= 2 }
            simGroups = simGroups
                .map { g -> g.filter { it.exists() } }
                .filter { it.size >= 2 }
        }) { p ->
            p.total = files.size.toLong()
            files.forEachIndexed { i, f ->
                p.check()
                trash.moveToTrash(f)
                p.advanceTo(i + 1L, f.name)
            }
        }
    }

    // ---------- analisador de espaço ----------

    fun openAnalyzer() {
        screen = Screen.ANALYZER
        if (analysis == null && !analyzing) scanSpace()
    }

    fun scanSpace() {
        if (analyzing) return
        analyzing = true
        analysisStale = false
        analyzeSeen = 0
        analyzeJob = viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                SpaceAnalyzer.scan(
                    root = root,
                    topN = 50,
                    isCancelled = { !isActive },
                    onProgress = { analyzeSeen = it },
                )
            }
            analysis = report
            bigFiles = report?.biggestFiles ?: emptyList()
            analyzerDir = root
            analyzing = false
        }
    }

    fun cancelAnalysis() {
        analyzeJob?.cancel()
        analyzing = false
    }

    fun selectAnalyzerTab(tab: Int) {
        analyzerTab = tab
    }

    fun analyzerOpen(dir: File) {
        analyzerDir = dir
    }

    fun analyzerUp() {
        if (analyzerDir != root) analyzerDir = analyzerDir.parentFile ?: root
    }

    fun trashBigFile(file: File) {
        runOp("Movendo para a lixeira", "Na lixeira", afterwards = {
            bigFiles = bigFiles.filter { it.first.exists() }
            analysisStale = true
        }) { _ -> trash.moveToTrash(file) }
    }

    // ---------- recentes ----------

    fun openRecent() {
        screen = Screen.RECENT
        loadRecent()
    }

    fun selectRecentDays(days: Int) {
        recentDays = days
        loadRecent()
    }

    private fun loadRecent() {
        recentJob?.cancel()
        recentLoading = true
        val since = System.currentTimeMillis() - recentDays * DAY_MS
        recentJob = viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                RecentFinder.find(
                    root = root,
                    since = since,
                    skipDir = { it.name.startsWith(".") || (it.parentFile == root && it.name == "Android") },
                    isCancelled = { !isActive },
                )
            }
            recentItems = found
            recentLoading = false
        }
    }

    // ---------- util ----------

    private fun runIo(okMessage: String? = null, work: () -> Unit) {
        runOp(null, okMessage) { _ -> work() }
    }

    /**
     * Roda [work] fora da tela principal. Com [label], mostra a barra de progresso com CANCELAR;
     * sem [label], só a barrinha indeterminada. [afterwards] roda sempre no fim (deu certo ou não).
     */
    private fun runOp(
        label: String?,
        okMessage: String?,
        afterwards: (() -> Unit)? = null,
        work: (OpProgress) -> Unit,
    ) {
        if (busy) {
            message = "Aguarde a operação atual terminar"
            return
        }
        cancelRequested = false
        busy = true
        op = label?.let { OpState(it, 0L, 0L, "") }
        viewModelScope.launch {
            var lastUi = 0L
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    work(
                        OpProgress(
                            cancelled = { cancelRequested },
                            report = { done, total, name ->
                                val now = System.nanoTime()
                                if (label != null && (now - lastUi > 80_000_000L || done >= total)) {
                                    lastUi = now
                                    op = OpState(label, done, total, name)
                                }
                            },
                        ),
                    )
                }
            }
            busy = false
            op = null
            result.onFailure { message = if (it is CancelledException) "Cancelado" else "Erro: ${it.message}" }
                .onSuccess { okMessage?.let { m -> message = m } }
            afterwards?.invoke()
            refresh()
            if (screen == Screen.TRASH) refreshTrash()
        }
    }
}
