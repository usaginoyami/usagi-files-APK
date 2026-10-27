package com.usaginoyami.files

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import com.usaginoyami.theme.UsagiKey

@Composable
fun PermissionGate(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(UsagiColors.Background).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.mascote_usaginoyami),
            contentDescription = null,
            modifier = Modifier.fillMaxWidth().height(260.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(16.dp))
        Text("Usagi Files", color = UsagiColors.Silver, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Pra funcionar como gerenciador de arquivos, o app precisa da permissão \"Acesso a todos os arquivos\". Ela só é usada neste celular, nada sai daqui.",
            color = UsagiColors.Silver.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(20.dp))
        UsagiKey("DAR ACESSO", onGrant, Modifier.fillMaxWidth().height(56.dp), filled = true)
    }
}

@Composable
internal fun ScreenHeader(title: String, onBack: () -> Unit, content: @Composable () -> Unit = {}) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            UsagiChip("← VOLTAR", onBack)
            Text(title, color = UsagiColors.Silver, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
fun TrashScreen(vm: FilesViewModel) {
    var confirmEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshTrash() }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        ScreenHeader("🗑 Lixeira", { vm.back() }) {
            if (vm.trashItems.isNotEmpty()) {
                val total = vm.trashItems.sumOf { it.size }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${vm.trashItems.size} item(ns) · ${formatSize(total)}", color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 13.sp)
                    UsagiChip("ESVAZIAR", { confirmEmpty = true })
                }
                Spacer(Modifier.height(8.dp))
            }
            UsagiChip(
                "AUTO-LIMPAR: " + (if (vm.trashDays > 0) "${vm.trashDays} DIAS" else "NUNCA"),
                { vm.cycleTrashDays() },
            )
        }
        Spacer(Modifier.height(8.dp))
        if (vm.trashItems.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.mascote_usaginoyami),
                    contentDescription = null,
                    modifier = Modifier.fillMaxHeight(0.7f).alpha(0.18f),
                    contentScale = ContentScale.Fit,
                )
                Text("A lixeira está vazia.", color = UsagiColors.Silver.copy(alpha = 0.8f))
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.trashItems, key = { it.id }) { item ->
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.fillMaxWidth().clip(shape).background(UsagiColors.Surface).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text((if (item.isDir) "📁 " else "") + item.name, color = UsagiColors.Silver, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${formatSize(item.size)} · apagado em ${formatDate(item.deletedAt)}",
                            color = UsagiColors.Silver.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                        )
                        Text(
                            item.originalPath.removePrefix(vm.root.path),
                            color = LocalUsagiPalette.current.accent,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            UsagiChip("RESTAURAR", { vm.restore(item) })
                            UsagiChip("APAGAR DE VEZ", { vm.deleteForever(item) })
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            containerColor = UsagiColors.Surface,
            titleContentColor = UsagiColors.Silver,
            textContentColor = UsagiColors.Silver,
            title = { Text("Esvaziar a lixeira?") },
            text = { Text("Isso apaga tudo de vez e não dá pra desfazer.") },
            confirmButton = { TextButton({ vm.emptyTrash(); confirmEmpty = false }) { Text("ESVAZIAR") } },
            dismissButton = { TextButton({ confirmEmpty = false }) { Text("CANCELAR") } },
        )
    }
}

@Composable
fun DuplicatesScreen(vm: FilesViewModel, imageLoader: ImageLoader) {
    val palette = LocalUsagiPalette.current
    val similar = vm.dupMode == 1
    val scanning = if (similar) vm.simScanning else vm.dupScanning
    val scanned = if (similar) vm.simScanned else vm.dupScanned
    val groupCount = if (similar) vm.simGroups.size else vm.dupGroups.size
    val savings = remember(vm.simGroups, vm.dupGroups, similar) {
        if (similar) vm.simGroups.sumOf { g -> g.drop(1).sumOf { it.length() } } else vm.dupGroups.sumOf { it.wasted }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        ScreenHeader(if (similar) "Imagens parecidas" else "Duplicados", { vm.back() }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                UsagiChip(if (similar) "IGUAIS" else "● IGUAIS", { vm.selectDupMode(0) })
                UsagiChip(if (similar) "● PARECIDAS" else "PARECIDAS", { vm.selectDupMode(1) })
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                UsagiChip("ONDE: " + (vm.dupScope?.name?.uppercase() ?: "TUDO"), { vm.toggleDupScope() })
                UsagiChip(
                    "TAMANHO MÍN.: " + (if (vm.dupMinSize <= 1L) "QUALQUER" else formatSize(vm.dupMinSize)),
                    { vm.cycleDupMinSize() },
                )
                if (similar) {
                    val label = when (vm.simDistance) {
                        4 -> "RIGOROSA"
                        8 -> "NORMAL"
                        else -> "SOLTA"
                    }
                    UsagiChip("COMPARAÇÃO: $label", { vm.cycleSimDistance() })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (scanning) {
                    UsagiChip("PARAR", { vm.cancelScan() })
                    Text(
                        if (similar) "${vm.simProgress} de ${vm.simTotal} imagens analisadas…" else "${vm.dupProgress} arquivos vistos…",
                        color = UsagiColors.Silver.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                    )
                } else {
                    UsagiChip(
                        if (scanned) "ESCANEAR DE NOVO" else "ESCANEAR",
                        { if (similar) vm.scanSimilar() else vm.scanDuplicates() },
                    )
                }
            }
            if (groupCount > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "$groupCount grupos · dá pra liberar ${if (similar) "cerca de " else ""}${formatSize(savings)}",
                    color = palette.accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    UsagiChip("MARCAR EXTRAS", { vm.selectExtras() })
                    if (vm.dupSelected.isNotEmpty()) {
                        UsagiChip("NA LIXEIRA (${vm.dupSelected.size})", { vm.trashSelectedDuplicates() })
                        UsagiChip("DESMARCAR", { vm.clearDupSelection() })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        when {
            scanning -> Unit
            scanned && groupCount == 0 ->
                Text(
                    if (similar) "Nenhuma imagem parecida encontrada. 🎉" else "Nenhum duplicado encontrado. 🎉",
                    color = UsagiColors.Silver.copy(alpha = 0.8f),
                    modifier = Modifier.padding(8.dp),
                )
            !scanned ->
                Text(
                    if (similar) {
                        "Acha fotos quase iguais (rajada, o mesmo print salvo duas vezes, versão redimensionada). Analisa até as 8 mil imagens mais recentes. \"Marcar extras\" mantém a maior de cada grupo. Nada é apagado de vez: vai pra lixeira."
                    } else {
                        "Compara o conteúdo dos arquivos (não só o nome). Escolha onde procurar e o tamanho mínimo (arquivos pequenos demais costumam ser só lixo de apps). \"Marcar extras\" mantém o arquivo mais antigo de cada grupo e marca as cópias. Nada é apagado de vez: vai pra lixeira."
                    },
                    color = UsagiColors.Silver.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(8.dp),
                )
        }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (similar) {
                items(vm.simGroups, key = { it.first().path }) { files ->
                    GroupCard("${files.size} imagens parecidas", files, "maior · ", vm, imageLoader)
                }
            } else {
                items(vm.dupGroups, key = { it.files.first().path }) { group ->
                    GroupCard("${group.files.size} cópias · ${formatSize(group.size)} cada", group.files, "mais antigo · ", vm, imageLoader)
                }
            }
        }
    }
}

@Composable
private fun GroupCard(title: String, files: List<java.io.File>, firstLabel: String, vm: FilesViewModel, imageLoader: ImageLoader) {
    val palette = LocalUsagiPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(UsagiColors.Surface).padding(8.dp)) {
        Text(title, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        files.forEachIndexed { index, file ->
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FileThumb(file, imageLoader, Modifier.size(40.dp))
                Column(Modifier.weight(1f)) {
                    Text(file.name, color = UsagiColors.Silver, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (index == 0) firstLabel else "") + formatSize(file.length()) + " · " + (file.parent?.removePrefix(vm.root.path).orEmpty()),
                        color = UsagiColors.Silver.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Checkbox(checked = file in vm.dupSelected, onCheckedChange = { vm.toggleDup(file) })
            }
        }
    }
}
