package com.example.frameforge.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.frameforge.log.AppLogger
import com.example.frameforge.ui.theme.StudioTheme
import java.io.File

data class ExportedArtifact(
    val file: File,
    val mimeType: String,
    val shareTitle: String,
    val publicHint: String? = null
)

object ExportShareHelper {
    fun shareExportedFile(
        context: Context,
        file: File,
        mimeType: String,
        title: String
    ): Boolean {
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, title))
            true
        } catch (e: Exception) {
            AppLogger.e("EXPORT_SHARE_ERR", "Share failed for ${file.name}", e)
            false
        }
    }
}

@Composable
fun ExportCompletedBanner(
    artifact: ExportedArtifact?,
    onShare: (ExportedArtifact) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (artifact == null) return
    Row(
        modifier = modifier
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioTheme.PanelSurface.copy(alpha = 0.96f))
            .border(1.dp, StudioTheme.AudioEmerald.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = StudioTheme.AudioEmerald,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildString {
                    append("Saved to ")
                    append(artifact.file.absolutePath)
                },
                color = StudioTheme.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!artifact.publicHint.isNullOrBlank()) {
                Text(
                    text = "Also published to ${artifact.publicHint}",
                    color = StudioTheme.TextSecondary,
                    fontSize = 9.5.sp
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(StudioTheme.CoralAccent)
                .clickable { onShare(artifact) }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Share, contentDescription = "Share Export", tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Share", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Dismiss Export Banner", tint = StudioTheme.TextMuted, modifier = Modifier.size(15.dp))
        }
    }
}
