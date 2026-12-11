// SPDX-License-Identifier: AGPL-3.0-only
// Cut-point Transition Picker Sheet UX inspired by klipp EdgeTransition.kt (GPL-3.0-only).
package com.example.frameforge.ui.videoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.frameforge.model.NleClipTransition
import com.example.frameforge.model.NleTransitionKind
import com.example.frameforge.ui.theme.StudioHairlineHorizontal
import com.example.frameforge.ui.theme.StudioTheme

private val DURATION_PRESETS_MS = listOf(250L, 500L, 1_000L, 1_500L)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitionPickerSheet(
    clipTitle: String,
    isAudioCut: Boolean,
    currentTransition: NleClipTransition?,
    onApply: (NleClipTransition?) -> Unit,
    onDismiss: () -> Unit
) {
    val availableKinds = remember(isAudioCut) {
        if (isAudioCut) NleTransitionKind.audioTransitions() else NleTransitionKind.videoTransitions()
    }
    var selectedKind by remember(currentTransition, isAudioCut) {
        mutableStateOf(
            currentTransition?.kind?.takeIf { it in availableKinds } ?: availableKinds.first()
        )
    }
    var selectedDurationMs by remember(currentTransition) {
        mutableLongStateOf(currentTransition?.durationMs?.coerceIn(100L, 3_000L) ?: 500L)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudioTheme.PanelSurface,
            modifier = Modifier
                .widthIn(min = 300.dp, max = 460.dp)
                .border(1.dp, StudioTheme.HairlineBright, RoundedCornerShape(16.dp))
                .testTag("transition_picker_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (isAudioCut) StudioTheme.AudioCyan else StudioTheme.CoralAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = if (isAudioCut) "Audio Cut Crossfade" else "Cut Transition",
                                color = StudioTheme.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Into: $clipTitle",
                                color = StudioTheme.TextSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = StudioTheme.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }

                StudioHairlineHorizontal()

                // Duration Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Duration", color = StudioTheme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DURATION_PRESETS_MS.forEach { durMs ->
                            val isSel = selectedDurationMs == durMs
                            val label = if (durMs % 1_000L == 0L) "${durMs / 1_000L}.0s" else "%.2fs".format(durMs / 1000f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) StudioTheme.VideoIndigo.copy(alpha = 0.28f) else StudioTheme.SidebarSurface)
                                    .border(
                                        1.dp,
                                        if (isSel) StudioTheme.VideoIndigo else StudioTheme.Hairline,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { selectedDurationMs = durMs }
                                    .padding(vertical = 7.dp)
                                    .testTag("transition_dur_$durMs"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSel) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Transition Kind Picker
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Effect", color = StudioTheme.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = if (isAudioCut) 56.dp else 160.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableKinds.forEach { kind ->
                            val isSel = selectedKind == kind
                            val accent = if (isAudioCut) StudioTheme.AudioCyan else StudioTheme.CoralAccent
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) accent.copy(alpha = 0.24f) else StudioTheme.SidebarSurface)
                                    .border(
                                        1.dp,
                                        if (isSel) accent else StudioTheme.Hairline,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { selectedKind = kind }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                                    .testTag("transition_kind_${kind.name.lowercase()}")
                            ) {
                                Text(
                                    text = kind.label,
                                    color = if (isSel) StudioTheme.TextPrimary else StudioTheme.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                StudioHairlineHorizontal()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentTransition != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioTheme.ErrorRed.copy(alpha = 0.16f))
                                .border(1.dp, StudioTheme.ErrorRed.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .clickable {
                                    onApply(null)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("transition_remove_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = StudioTheme.ErrorRed, modifier = Modifier.size(14.dp))
                            Text("Remove", color = StudioTheme.ErrorRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            onApply(NleClipTransition(kind = selectedKind, durationMs = selectedDurationMs))
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isAudioCut) StudioTheme.AudioCyan else StudioTheme.CoralAccent,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("transition_apply_btn")
                    ) {
                        Text("Apply", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
