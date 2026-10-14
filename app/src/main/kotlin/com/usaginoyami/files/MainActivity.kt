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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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
            var paletteIndex by rememberSaveable { mutableIntStateOf(0) }
            UsagiTheme(palette = UsagiPalettes.all[paletteIndex]) {
                if (granted) {
                    FilesApp(
                        vm = vm,
                        imageLoader = imageLoader,
                        onCyclePalette = { paletteIndex = (paletteIndex + 1) % UsagiPalettes.all.size },
                        onOpenFile = ::openFile,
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
        if (granted) vm.refresh()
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

    private fun openFile(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Nenhum app para abrir ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }
}
