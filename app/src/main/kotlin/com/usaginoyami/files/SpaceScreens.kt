package com.usaginoyami.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import java.io.File

/** Quanto cada pasta ocupa e quais são os maiores arquivos do armazenamento. */
@Composable
fun AnalyzerScreen(vm: FilesViewModel, imageLoader: ImageLoader, onOpenFile: (File) -> Unit) {
    val palette = LocalUsagiPalette.current
    val report = vm.analysis
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        ScreenHeader("📊 Espaço", { vm.back() }) {
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.analyzing) {
                    UsagiChip("PARAR", { vm.cancelAnalysis() })
                    Text("${vm.analyzeSeen} arquivos vistos…", color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 13.sp)
                } else {
                    UsagiChip("ESCANEAR DE NOVO", { vm.scanSpace() })
                    UsagiChip(if (vm.analyzerTab == 0) "● PASTAS" else "PASTAS", { vm.selectAnalyzerTab(0) })
                    UsagiChip(if (vm.analyzerTab == 1) "● MAIORES ARQUIVOS" else "MAIORES ARQUIVOS", { vm.selectAnalyzerTab(1) })
                }
            }
            if (report != null && !vm.analyzing) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Em uso por arquivos: ${formatSize(report.total)} · ${report.fileCount} arquivos",
                    color = palette.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (vm.analysisStale) {
                    Text(
                        "Você apagou algo: as pastas ainda mostram os tamanhos antigos. Escaneie de novo para atualizar.",
                        color = UsagiColors.Silver.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        when {
            vm.analyzing -> Text("Medindo o armazenamento… pode levar um tempinho.", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
            report == null -> Text("Toque em ESCANEAR DE NOVO para medir.", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
            vm.analyzerTab == 0 -> FoldersTab(vm, report)
            else -> BigFilesTab(vm, imageLoader, onOpenFile)
        }
    }
}

@Composable
private fun FoldersTab(vm: FilesViewModel, report: SpaceAnalyzer.Report) {
    val palette = LocalUsagiPalette.current
    val dir = vm.analyzerDir
    val dirTotal = report.sizeOf(dir)
    val folders = report.subfolders(dir)
    val loose = report.looseBytes(dir)

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (dir != vm.root) UsagiChip("↑ SUBIR", { vm.analyzerUp() })
        UsagiChip("ABRIR NO NAVEGADOR", { vm.showInBrowser(dir) })
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "🐰 " + dir.path.removePrefix(vm.root.path).ifEmpty { "/" } + " · " + formatSize(dirTotal),
        color = UsagiColors.Silver,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(8.dp))

    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(folders, key = { it.first.path }) { (folder, size) ->
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.fillMaxWidth().clip(shape).background(UsagiColors.Surface).clickable { vm.analyzerOpen(folder) }.padding(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("📁 " + folder.name, color = UsagiColors.Silver, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(formatSize(size), color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (dirTotal > 0) (size.toFloat() / dirTotal).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = palette.accent,
                    trackColor = UsagiColors.Background,
                )
            }
        }
        if (loose > 0) {
            item {
                Text(
                    "Arquivos soltos nesta pasta: ${formatSize(loose)}",
                    color = UsagiColors.Silver.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
        if (folders.isEmpty() && loose <= 0) {
            item { Text("Pasta vazia.", color = UsagiColors.Silver.copy(alpha = 0.6f), modifier = Modifier.padding(8.dp)) }
        }
    }
}

@Composable
private fun BigFilesTab(vm: FilesViewModel, imageLoader: ImageLoader, onOpenFile: (File) -> Unit) {
    val palette = LocalUsagiPalette.current
    if (vm.bigFiles.isEmpty()) {
        Text("Nenhum arquivo para mostrar.", color = UsagiColors.Silver.copy(alpha = 0.6f), modifier = Modifier.padding(8.dp))
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(vm.bigFiles, key = { it.first.path }) { (file, size) ->
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.fillMaxWidth().clip(shape).background(UsagiColors.Surface).clickable { onOpenFile(file) }.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FileThumb(file, imageLoader, Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(file.name, color = UsagiColors.Silver, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            file.parent?.removePrefix(vm.root.path).orEmpty(),
                            color = UsagiColors.Silver.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(formatSize(size), color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsagiChip("PASTA", { file.parentFile?.let { vm.showInBrowser(it) } })
                    UsagiChip("NA LIXEIRA", { vm.trashBigFile(file) })
                }
            }
        }
    }
}

/** Arquivos mexidos nos últimos dias (downloads, prints, fotos novas). */
@Composable
fun RecentScreen(vm: FilesViewModel, imageLoader: ImageLoader, onOpenFile: (File) -> Unit) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        ScreenHeader("🕘 Recentes", { vm.back() }) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilesViewModel.RECENT_DAY_STEPS.forEach { days ->
                    val label = if (days == 1) "24 H" else "$days DIAS"
                    UsagiChip(if (vm.recentDays == days) "● $label" else label, { vm.selectRecentDays(days) })
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Toque para abrir · toque longo para ir até a pasta",
                color = UsagiColors.Silver.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        when {
            vm.recentLoading -> Text("Procurando…", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
            vm.recentItems.isEmpty() -> Text("Nada novo nesse período.", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(vm.recentItems, key = { it.path }) { file ->
                    FileRow(
                        file = file,
                        selected = false,
                        imageLoader = imageLoader,
                        subtitle = file.parent?.removePrefix(vm.root.path).orEmpty(),
                        onClick = { onOpenFile(file) },
                        onLongClick = { file.parentFile?.let { vm.showInBrowser(it) } },
                    )
                }
            }
        }
    }
}
