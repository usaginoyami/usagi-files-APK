package com.usaginoyami.files

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usaginoyami.theme.LocalUsagiPalette
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors

// ---------- Organizador ----------

@Composable
fun OrganizerScreen(vm: FilesViewModel) {
    var creating by remember { mutableStateOf(false) }
    val palette = LocalUsagiPalette.current
    val here = vm.currentDir.path.removePrefix(vm.root.path).ifEmpty { "/" }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        ScreenHeader("🗂 Organizador", { vm.back() }) {
            Text(
                "Cada regra pega os arquivos soltos de uma pasta e move para outra. Você vê a prévia antes de mover, e nada é apagado.",
                color = UsagiColors.Silver.copy(alpha = 0.7f),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
            UsagiChip("+ NOVA REGRA PARA $here", { creating = true })
        }
        Spacer(Modifier.height(8.dp))
        if (vm.rules.isEmpty()) {
            Text(
                "Nenhuma regra ainda. Abra no navegador a pasta que quer organizar (ex.: Download) e toque em NOVA REGRA.",
                color = UsagiColors.Silver.copy(alpha = 0.7f),
                modifier = Modifier.padding(8.dp),
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.rules, key = { it.id }) { rule ->
                val shape = RoundedCornerShape(12.dp)
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(UsagiColors.Surface).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(rule.summary(vm.root), color = UsagiColors.Silver, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UsagiChip(if (vm.organizePlanning) "PROCURANDO…" else "PRÉVIA E MOVER", { vm.previewRule(rule) })
                        UsagiChip("APAGAR REGRA", { vm.deleteRule(rule) })
                    }
                }
            }
        }
    }

    if (creating) {
        NewRuleDialog(
            sourceLabel = here,
            onCreate = { kind, days, name, dest ->
                vm.addRule(kind, days, name, dest)
                creating = false
            },
            onDismiss = { creating = false },
        )
    }

    vm.organizePlan?.let { plan ->
        val shown = plan.files.take(12)
        AlertDialog(
            onDismissRequest = { vm.dismissPlan() },
            containerColor = UsagiColors.Surface,
            titleContentColor = UsagiColors.Silver,
            textContentColor = UsagiColors.Silver,
            title = { Text(if (plan.files.isEmpty()) "Nada para mover" else "Mover ${plan.files.size} arquivo(s)?") },
            text = {
                if (plan.files.isEmpty()) {
                    Text("Nenhum arquivo da pasta bate com essa regra agora.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${formatSize(plan.bytes)} → " + plan.destDir.path.removePrefix(vm.root.path),
                            color = palette.accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                        shown.forEach { Text("• " + it.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (plan.files.size > shown.size) Text("… e mais ${plan.files.size - shown.size}", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                if (plan.files.isNotEmpty()) TextButton({ vm.runPlan() }) { Text("MOVER") } else TextButton({ vm.dismissPlan() }) { Text("FECHAR") }
            },
            dismissButton = { if (plan.files.isNotEmpty()) TextButton({ vm.dismissPlan() }) { Text("CANCELAR") } },
        )
    }
}

@Composable
private fun NewRuleDialog(
    sourceLabel: String,
    onCreate: (FileKind?, Int, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val kinds = FilesViewModel.KIND_STEPS.filter { it != FileKind.FOLDER }
    val ages = listOf(0, 7, 30, 90, 365)
    var kind by remember { mutableStateOf<FileKind?>(FileKind.IMAGE) }
    var days by remember { mutableStateOf(30) }
    var name by remember { mutableStateOf("") }
    var dest by remember { mutableStateOf("Imagens") }
    var destEdited by remember { mutableStateOf(false) }

    fun defaultDest(k: FileKind?) = k?.label?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Organizados"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = UsagiColors.Surface,
        titleContentColor = UsagiColors.Silver,
        textContentColor = UsagiColors.Silver,
        title = { Text("Nova regra") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pasta de origem: $sourceLabel", fontSize = 13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsagiChip("TIPO: ${kind?.label ?: "TODOS"}", {
                        kind = kinds[(kinds.indexOf(kind) + 1) % kinds.size]
                        if (!destEdited) dest = defaultDest(kind)
                    })
                    UsagiChip("IDADE: " + (if (days == 0) "QUALQUER" else "+$days DIAS"), {
                        days = ages[(ages.indexOf(days) + 1) % ages.size]
                    })
                }
                RuleField(name, "Nome contém (opcional)") { name = it }
                RuleField(dest, "Mover para") {
                    dest = it
                    destEdited = true
                }
                Text(
                    "Destino sem \"/\" no começo é uma subpasta da origem. Com \"/\" é um caminho a partir do armazenamento (ex.: /Backup/Prints).",
                    fontSize = 11.sp,
                    color = UsagiColors.Silver.copy(alpha = 0.6f),
                )
            }
        },
        confirmButton = { TextButton({ onCreate(kind, days, name, dest) }) { Text("CRIAR") } },
        dismissButton = { TextButton(onDismiss) { Text("CANCELAR") } },
    )
}

@Composable
private fun RuleField(value: String, label: String, onChange: (String) -> Unit) {
    val palette = LocalUsagiPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(label) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = UsagiColors.Silver,
            unfocusedTextColor = UsagiColors.Silver,
            focusedBorderColor = palette.glow,
            unfocusedBorderColor = palette.accent.copy(alpha = 0.5f),
            cursorColor = palette.glow,
            focusedLabelColor = palette.glow,
            unfocusedLabelColor = UsagiColors.Silver.copy(alpha = 0.6f),
        ),
    )
}

// ---------- Limpeza rápida ----------

@Composable
fun CleanupScreen(vm: FilesViewModel) {
    val palette = LocalUsagiPalette.current
    val found = vm.cleanup
    var confirmForever by remember { mutableStateOf(false) }
    val selectedItems = found?.let { f -> vm.cleanupSelected.sumOf { f.getValue(it).items.size } } ?: 0
    val selectedBytes = found?.let { f -> vm.cleanupSelected.sumOf { f.getValue(it).bytes } } ?: 0L

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        ScreenHeader("🧹 Limpeza rápida", { vm.back() }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.cleanupScanning) {
                    UsagiChip("PARAR", { vm.cancelCleanupScan() })
                    Text("${vm.cleanupSeen} arquivos vistos…", color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 13.sp)
                } else {
                    UsagiChip("ESCANEAR DE NOVO", { vm.scanCleanup() })
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        when {
            vm.cleanupScanning -> Text("Procurando o que dá pra limpar…", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
            found == null -> Text("Toque em ESCANEAR DE NOVO.", color = UsagiColors.Silver.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Cleanup.Category.entries, key = { it.name }) { category ->
                    val f = found.getValue(category)
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(UsagiColors.Surface).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = category in vm.cleanupSelected,
                            onCheckedChange = { vm.toggleCleanupCategory(category) },
                            enabled = f.items.isNotEmpty(),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${category.emoji} ${category.title}", color = UsagiColors.Silver, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (f.items.isEmpty()) "Nada encontrado" else "${f.items.size} item(ns)" + (if (f.bytes > 0) " · ${formatSize(f.bytes)}" else ""),
                                color = palette.accent,
                                fontSize = 13.sp,
                            )
                            Text(category.hint, color = UsagiColors.Silver.copy(alpha = 0.55f), fontSize = 11.sp)
                            f.items.take(3).forEach {
                                Text("• " + it.name, color = UsagiColors.Silver.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        if (found != null && !vm.cleanupScanning) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (selectedItems == 0) "Nada marcado" else "Marcado: $selectedItems item(ns) · ${formatSize(selectedBytes)}",
                color = UsagiColors.Silver,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UsagiChip(if (vm.cleanupForever) "APAGAR DE VEZ: SIM" else "APAGAR DE VEZ: NÃO", { vm.toggleCleanupForever() })
                if (selectedItems > 0) {
                    UsagiChip(
                        if (vm.cleanupForever) "APAGAR" else "MANDAR PARA A LIXEIRA",
                        { if (vm.cleanupForever) confirmForever = true else vm.runCleanup() },
                    )
                }
            }
            if (!vm.cleanupForever) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Na lixeira o espaço só é liberado quando você esvaziar a lixeira.",
                    color = UsagiColors.Silver.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (confirmForever) {
        AlertDialog(
            onDismissRequest = { confirmForever = false },
            containerColor = UsagiColors.Surface,
            titleContentColor = UsagiColors.Silver,
            textContentColor = UsagiColors.Silver,
            title = { Text("Apagar de vez?") },
            text = { Text("$selectedItems item(ns), ${formatSize(selectedBytes)}. Isso não dá pra desfazer.") },
            confirmButton = { TextButton({ confirmForever = false; vm.runCleanup() }) { Text("APAGAR") } },
            dismissButton = { TextButton({ confirmForever = false }) { Text("CANCELAR") } },
        )
    }
}
