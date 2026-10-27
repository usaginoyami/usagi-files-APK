package com.usaginoyami.files

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.ImageLoader
import coil.compose.AsyncImage
import com.usaginoyami.theme.UsagiChip
import com.usaginoyami.theme.UsagiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Visualizador embutido: desliza entre imagens, vídeos, áudios e textos da mesma pasta. */
@Composable
fun ViewerScreen(vm: FilesViewModel, imageLoader: ImageLoader, onOpenExternal: (File) -> Unit) {
    val files = vm.viewerFiles
    if (files.isEmpty()) {
        LaunchedEffect(Unit) { vm.back() }
    } else {
        ViewerContent(vm, files, imageLoader, onOpenExternal)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ViewerContent(vm: FilesViewModel, files: List<File>, imageLoader: ImageLoader, onOpenExternal: (File) -> Unit) {
    val pagerState = rememberPagerState(initialPage = vm.viewerIndex.coerceIn(0, files.lastIndex)) { files.size }
    var zoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            vm.onViewerPage(page)
            zoomed = false
        }
    }
    val current = files[pagerState.currentPage.coerceIn(0, files.lastIndex)]

    Column(Modifier.fillMaxSize().background(UsagiColors.Black)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UsagiChip("← VOLTAR", { vm.back() })
            Column(Modifier.weight(1f)) {
                Text(current.name, color = UsagiColors.Silver, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${pagerState.currentPage + 1} / ${files.size} · ${formatSize(current.length())}",
                    color = UsagiColors.Silver.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                )
            }
            UsagiChip("OUTRO APP", { onOpenExternal(current) })
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            userScrollEnabled = !zoomed,
            key = { files[it].path },
        ) { page ->
            val file = files[page]
            when (Viewable.kindOf(file)) {
                ViewKind.IMAGE -> ZoomableImage(file, imageLoader) { zoomed = it }
                ViewKind.VIDEO -> MediaView(file, audio = false)
                ViewKind.AUDIO -> MediaView(file, audio = true)
                ViewKind.TEXT -> TextView(file)
                null -> Unit
            }
        }
    }
}

/** Imagem com zoom de pinça e toque duplo. Com zoom 1× o dedo continua passando de página. */
@Composable
private fun ZoomableImage(file: File, imageLoader: ImageLoader, onZoomChange: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                    onZoomChange(scale > 1f)
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (zoom != 1f || pan != Offset.Zero) {
                                scale = (scale * zoom).coerceIn(1f, 6f)
                                val maxX = box.width * (scale - 1f) / 2f
                                val maxY = box.height * (scale - 1f) / 2f
                                offset = if (scale > 1f) {
                                    Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
                                } else {
                                    Offset.Zero
                                }
                                onZoomChange(scale > 1.01f)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        AsyncImage(
            model = file,
            imageLoader = imageLoader,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

/** Vídeo e áudio com o player simples do Android (sem biblioteca extra). */
@Composable
private fun MediaView(file: File, audio: Boolean) {
    val holder = remember(file) { arrayOfNulls<VideoView>(1) }
    DisposableEffect(file) {
        onDispose { holder[0]?.stopPlayback() }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (audio) Text("🎵\n" + file.name, color = UsagiColors.Silver, fontSize = 18.sp, modifier = Modifier.padding(24.dp))
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                VideoView(ctx).apply {
                    val controller = MediaController(ctx)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setVideoURI(Uri.fromFile(file))
                    setOnPreparedListener { start() }
                    setOnErrorListener { _, _, _ -> true }
                    holder[0] = this
                }
            },
        )
    }
}

@Composable
private fun TextView(file: File) {
    val preview by produceState<Viewable.TextPreview?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { Viewable.readTextPreview(file) }.getOrNull() }
    }
    val p = preview
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        when {
            p == null -> Text("Carregando…", color = UsagiColors.Silver.copy(alpha = 0.7f))
            p.binary -> Text("Esse arquivo parece binário, não dá pra mostrar como texto.", color = UsagiColors.Silver.copy(alpha = 0.7f))
            p.text.isEmpty() -> Text("Arquivo vazio.", color = UsagiColors.Silver.copy(alpha = 0.7f))
            else -> {
                Text(p.text, color = UsagiColors.Silver, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                if (p.truncated) {
                    Text("… (mostrando só o começo do arquivo)", color = UsagiColors.Silver.copy(alpha = 0.6f), fontSize = 12.sp)
                }
            }
        }
    }
}
