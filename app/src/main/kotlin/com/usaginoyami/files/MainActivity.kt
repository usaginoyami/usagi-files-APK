package com.usaginoyami.files

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.usaginoyami.theme.UsagiPalettes
import com.usaginoyami.theme.UsagiTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val vm: FilesViewModel by viewModels()
    private var granted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val imageLoader = ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()

        setContent {
            UsagiTheme(palette = UsagiPalettes.all[vm.paletteIndex.coerceIn(0, UsagiPalettes.all.lastIndex)]) {
                if (granted) {
                    FilesApp(
                        vm = vm,
                        imageLoader = imageLoader,
                        onCyclePalette = { vm.cyclePalette() },
                        onOpenFile = ::openFile,
                        onShare = ::shareFiles,
                    )
                } else {
                    PermissionGate(onGrant = ::requestAccess)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        granted = Environment.isExternalStorageManager()
        if (granted) vm.onPermissionGranted()
    }

    private fun requestAccess() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")),
            )
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    private fun mimeOf(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"

    private fun openFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mimeOf(file))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Nenhum app para abrir ${file.name}", Toast.LENGTH_SHORT).show()
        } catch (e: IllegalArgumentException) {
            Toast.makeText(this, "Não consegui abrir ${file.name} daqui", Toast.LENGTH_SHORT).show()
        }
    }

    /** Compartilha arquivos (pastas não entram) pelo menu de compartilhamento do Android. */
    private fun shareFiles(files: List<File>) {
        if (files.isEmpty()) {
            Toast.makeText(this, "Selecione arquivos (pastas não podem ser compartilhadas)", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uris = ArrayList(files.map { FileProvider.getUriForFile(this, "$packageName.fileprovider", it) })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).setType(mimeOf(files.first())).putExtra(Intent.EXTRA_STREAM, uris.first())
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Compartilhar"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Nenhum app para compartilhar", Toast.LENGTH_SHORT).show()
        } catch (e: IllegalArgumentException) {
            Toast.makeText(this, "Não consegui compartilhar esse arquivo", Toast.LENGTH_SHORT).show()
        }
    }
}
