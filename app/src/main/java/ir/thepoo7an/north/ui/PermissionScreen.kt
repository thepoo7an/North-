package ir.thepoo7an.north.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.thepoo7an.north.ui.theme.NorthColors

/**
 * Shown instead of a black screen when camera access was refused. Android only shows the
 * system prompt twice, after which the button here has to send the user to system settings.
 */
@Composable
fun PermissionScreen(permanentlyDenied: Boolean, onRetry: () -> Unit, onOpenGallery: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().background(NorthColors.Black).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("North needs the camera", style = MaterialTheme.typography.headlineSmall, color = NorthColors.Cream)
        Spacer(Modifier.height(12.dp))
        Text(
            if (permanentlyDenied) {
                "Camera access is off. Turn it on in Settings, then come back — or edit a photo from your library."
            } else {
                "To shoot photos and video, allow camera access when asked. You can still edit photos from your library."
            },
            color = NorthColors.TextDim, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Settings, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Open settings")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onOpenGallery, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Edit a photo instead", color = NorthColors.Cream)
        }
    }
}
