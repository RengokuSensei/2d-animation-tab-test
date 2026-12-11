// FrameForge (AGPL-3.0-only).
// Phase 5C-1: Text / Lower Thirds drawer panel & FontLibrary picker.

package com.example.frameforge.ui.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frameforge.model.NleTextPreset
import com.example.frameforge.model.NleTextStyle
import com.example.frameforge.model.NleVisualClip
import com.example.frameforge.model.VisualClipKind
import com.example.frameforge.text.FontLibrary
import com.example.frameforge.ui.theme.StudioTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextDrawerContent(
    selectedClip: NleVisualClip?,
    onAddTextPreset: (NleTextPreset) -> Unit,
    onUpdateTextStyle: (String, Boolean, (NleTextStyle) -> NleTextStyle) -> Unit,
    onImportCustomFont: () -> Unit
) {
    val context = LocalContext.current
    var fontRefreshTick by remember { mutableStateOf(0) }
    val fonts = remember(fontRefreshTick, FontLibrary.fontEpoch) {
        FontLibrary.listFonts(context)
    }

    Text(
        text = "ADD TEXT / LOWER THIRD",
        color = StudioTheme.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        NleTextPreset.entries.forEach { preset ->
            Row(
                modifier = Modifier
                    .testTag("add_text_preset_${preset.name.lowercase()}")
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioTheme.VideoIndigo.copy(alpha = 0.16f))
                    .border(1.dp, StudioTheme.VideoIndigo.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .clickable { onAddTextPreset(preset) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = StudioTheme.VideoIndigo, modifier = Modifier.size(13.dp))
                Text(preset.label, color = StudioTheme.TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    val textClip = selectedClip?.takeIf { it.kind == VisualClipKind.TEXT }
    val style = textClip?.textStyle
    if (textClip == null || style == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioTheme.PanelElevated)
                .border(1.dp, StudioTheme.Hairline, RoundedCornerShape(10.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "Tap a preset above to add a Title or Lower Third at the playhead, or select a Text clip on the timeline to edit its typography & font.",
                color = StudioTheme.TextSecondary,
                fontSize = 11.sp
            )
        }
        return
    }

    androidx.compose.material3.HorizontalDivider(color = StudioTheme.Hairline)

    Text(
        text = "CONTENT",
        color = StudioTheme.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )

    OutlinedTextField(
        value = style.text,
        onValueChange = { next ->
            onUpdateTextStyle(textClip.id, false) { it.copy(text = next) }
        },
        label = { Text("Headline", fontSize = 10.5.sp) },
        singleLine = false,
        maxLines = 3,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = StudioTheme.TextPrimary,
            unfocusedTextColor = StudioTheme.TextPrimary,
            focusedBorderColor = StudioTheme.VideoIndigo,
            unfocusedBorderColor = StudioTheme.HairlineBright,
            focusedLabelColor = StudioTheme.VideoIndigo,
            unfocusedLabelColor = StudioTheme.TextSecondary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("text_headline_input")
    )

    if (style.preset.isLowerThird || style.subtitle.isNotEmpty()) {
        OutlinedTextField(
            value = style.subtitle,
            onValueChange = { next ->
                onUpdateTextStyle(textClip.id, false) { it.copy(subtitle = next) }
            },
            label = { Text("Subtitle", fontSize = 10.5.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = StudioTheme.TextPrimary,
                unfocusedTextColor = StudioTheme.TextPrimary,
                focusedBorderColor = StudioTheme.VideoIndigo,
                unfocusedBorderColor = StudioTheme.HairlineBright,
                focusedLabelColor = StudioTheme.VideoIndigo,
                unfocusedLabelColor = StudioTheme.TextSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("text_subtitle_input")
        )
    }

    // FontLibrary section + .ttf/.otf SAF import
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "FONTS (${fonts.size})",
            color = StudioTheme.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Row(
            modifier = Modifier
                .testTag("import_font_btn")
                .clip(RoundedCornerShape(6.dp))
                .background(StudioTheme.CoralAccent.copy(alpha = 0.16f))
                .border(1.dp, StudioTheme.CoralAccent.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .clickable { onImportCustomFont() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Default.UploadFile, contentDescription = null, tint = StudioTheme.CoralAccent, modifier = Modifier.size(12.dp))
            Text("Import .ttf/.otf", color = StudioTheme.CoralAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        fonts.forEach { font ->
            val selected = style.fontId == font.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("font_item_${font.id}")
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) StudioTheme.VideoIndigo.copy(alpha = 0.22f) else StudioTheme.PanelElevated)
                    .border(
                        1.dp,
                        if (selected) StudioTheme.VideoIndigo else StudioTheme.Hairline,
                        RoundedCornerShape(7.dp)
                    )
                    .clickable {
                        onUpdateTextStyle(textClip.id, true) { it.copy(fontId = font.id) }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (font.isCustom) "${font.displayName} (Custom)" else font.displayName,
                    color = if (selected) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (font.isCustom) {
                    IconButton(
                        onClick = {
                            FontLibrary.deleteCustomFont(context, font.id)
                            if (selected) {
                                onUpdateTextStyle(textClip.id, true) { it.copy(fontId = "sans_bold") }
                            }
                            fontRefreshTick++
                        },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Remove Font",
                            tint = StudioTheme.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }

    // Size Slider
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Font Size", color = StudioTheme.TextSecondary, fontSize = 11.sp)
            Text("${style.fontSizeSp.toInt()} sp", color = StudioTheme.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = style.fontSizeSp.coerceIn(18f, 96f),
            onValueChange = { nextSize ->
                onUpdateTextStyle(textClip.id, false) { it.copy(fontSizeSp = nextSize) }
            },
            valueRange = 18f..96f,
            colors = SliderDefaults.colors(
                thumbColor = StudioTheme.VideoIndigo,
                activeTrackColor = StudioTheme.VideoIndigo,
                inactiveTrackColor = StudioTheme.HairlineBright
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }

    // Alignment + Shadow / Outline toggles
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(0 to "Left", 1 to "Center", 2 to "Right").forEach { (alignVal, label) ->
            val active = style.align == alignVal
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (active) StudioTheme.VideoIndigo.copy(alpha = 0.25f) else StudioTheme.PanelElevated)
                    .border(1.dp, if (active) StudioTheme.VideoIndigo else StudioTheme.Hairline, RoundedCornerShape(6.dp))
                    .clickable {
                        onUpdateTextStyle(textClip.id, true) { it.copy(align = alignVal) }
                    }
                    .padding(vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (active) StudioTheme.TextPrimary else StudioTheme.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val shadowActive = style.shadowEnabled
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(if (shadowActive) StudioTheme.AudioEmerald.copy(alpha = 0.2f) else StudioTheme.PanelElevated)
                .border(1.dp, if (shadowActive) StudioTheme.AudioEmerald else StudioTheme.Hairline, RoundedCornerShape(6.dp))
                .clickable {
                    onUpdateTextStyle(textClip.id, true) { it.copy(shadowEnabled = !it.shadowEnabled) }
                }
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Shadow", color = if (shadowActive) StudioTheme.TextPrimary else StudioTheme.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }

        val outlineActive = style.strokeWidthPx > 0.5f
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(if (outlineActive) StudioTheme.AudioEmerald.copy(alpha = 0.2f) else StudioTheme.PanelElevated)
                .border(1.dp, if (outlineActive) StudioTheme.AudioEmerald else StudioTheme.Hairline, RoundedCornerShape(6.dp))
                .clickable {
                    onUpdateTextStyle(textClip.id, true) {
                        it.copy(strokeWidthPx = if (it.strokeWidthPx > 0.5f) 0f else 4f)
                    }
                }
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Outline", color = if (outlineActive) StudioTheme.TextPrimary else StudioTheme.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    // Color swatches
    Text("TEXT COLOR", color = StudioTheme.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    val palette = listOf(0xFFFFFFFF, 0xFF11131A, 0xFFFF6E61, 0xFF6C7BFF, 0xFFFFD166, 0xFF2ED573, 0xFF4CC9F0)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        palette.forEach { hex ->
            val selected = style.textColorHex == hex
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(hex))
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) StudioTheme.CoralAccent else StudioTheme.HairlineBright,
                        shape = CircleShape
                    )
                    .clickable {
                        onUpdateTextStyle(textClip.id, true) { it.copy(textColorHex = hex) }
                    }
            )
        }
    }

    if (style.preset.isLowerThird || style.preset == NleTextPreset.CAPTION_BOX) {
        Spacer(Modifier.height(2.dp))
        Text("ACCENT / BAR COLOR", color = StudioTheme.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            palette.forEach { hex ->
                val selected = style.accentColorHex == hex
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) Color.White else StudioTheme.HairlineBright,
                            shape = CircleShape
                        )
                        .clickable {
                            onUpdateTextStyle(textClip.id, true) { it.copy(accentColorHex = hex) }
                        }
                )
            }
        }
    }
}
