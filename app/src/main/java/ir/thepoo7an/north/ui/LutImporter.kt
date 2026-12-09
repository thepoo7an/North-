package ir.thepoo7an.north.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import ir.thepoo7an.north.R
import ir.thepoo7an.north.effects.Lut
import ir.thepoo7an.north.effects.LutStore

/**
 * Returns a lambda that opens the system file picker for a .cube LUT, validates it, stores it
 * for next launch and hands the parsed look back to the caller.
 */
@Composable
fun rememberLutImporter(onImported: (Lut) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = runCatching {
            val name = displayName(context, uri).removeSuffix(".cube").removeSuffix(".CUBE").ifBlank { "Imported" }
            val text = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() } ?: error("empty file")
            // Parse once to validate, then store; LutStore.add returns the parsed LUT with the
            // id it will have when reloaded, so the caller can select it immediately.
            Lut.parseCube("probe", name, text)
            LutStore.add(context, name, text)
        }
        result.onSuccess(onImported)
        Toast.makeText(context,
            if (result.isSuccess) R.string.lut_imported else R.string.lut_invalid,
            Toast.LENGTH_SHORT).show()
    }
    return remember { { launcher.launch(arrayOf("*/*")) } }
}

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) ?: "" else "" }
        .orEmpty()
        .ifBlank { uri.lastPathSegment ?: "" }
