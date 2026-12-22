package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Grid4x4
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AvatarRigState
import com.example.model.CameraPreset
import com.example.ui.strings.StudioStrings
import com.example.ui.theme.EmeraldLive
import kotlin.math.roundToInt

@Composable
fun ViewportHudOverlay(
    rigState: AvatarRigState,
    strings: StudioStrings,
    hasUploadedPhotos: Boolean,
    viewportExpanded: Boolean,
    showExpandToggle: Boolean,
    onResetCamera: () -> Unit,
    onToggleWireframe: () -> Unit,
    onToggleRigGizmo: () -> Unit,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val presetLabel = when (rigState.cameraPreset) {
        CameraPreset.PORTRAIT -> strings.portraitView
        CameraPreset.HALF_BODY -> strings.halfBodyView
        CameraPreset.FULL_BODY -> strings.fullBodyView
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Top-left precision telemetry readout
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
                modifier = Modifier.border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
                    RoundedCornerShape(10.dp),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TelemetryReadout(
                            label = "YAW",
                            value = "${rigState.targetYawPercent.let { if (it > 0) "+$it" else "$it" }}%",
                            subValue = "${rigState.liveYawDegrees.roundToInt()}°",
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 1.dp, height = 22.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                        TelemetryReadout(
                            label = "PITCH",
                            value = "${rigState.targetPitchPercent.let { if (it > 0) "+$it" else "$it" }}%",
                            subValue = "${rigState.livePitchDegrees.roundToInt()}°",
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 1.dp, height = 22.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                        TelemetryReadout(
                            label = "BLINK",
                            value = "${(rigState.liveBlinkProgress * 100f).roundToInt()}%",
                            subValue = if (rigState.liveBlinkProgress > 0.65f) "CLOSED" else "OPEN",
                        )
                    }
                }
            }

            if (hasUploadedPhotos && rigState.photoProjectionEnabled) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        RoundedCornerShape(8.dp),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(EmeraldLive),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.hudProjectionActive,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Top-right quick viewport overlay tools (all unsized IconButtons = 48dp touch targets!)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ViewportOverlayIconButton(
                onClick = onToggleWireframe,
                active = rigState.wireframeEnabled,
                contentDescription = stringResource(R.string.cd_toggle_wireframe),
                testTag = "hud_wireframe_button",
            ) {
                Icon(
                    imageVector = Icons.Rounded.Grid4x4,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            ViewportOverlayIconButton(
                onClick = onToggleRigGizmo,
                active = rigState.rigGizmoEnabled,
                contentDescription = stringResource(R.string.cd_toggle_rig_gizmo),
                testTag = "hud_rig_gizmo_button",
            ) {
                Icon(
                    imageVector = Icons.Rounded.Hub,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            ViewportOverlayIconButton(
                onClick = onResetCamera,
                active = false,
                contentDescription = stringResource(R.string.cd_reset_camera),
                testTag = "hud_reset_camera_button",
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (showExpandToggle) {
                ViewportOverlayIconButton(
                    onClick = onToggleExpanded,
                    active = viewportExpanded,
                    contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                    testTag = "hud_expand_viewport_button",
                ) {
                    Icon(
                        imageVector = if (viewportExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Bottom strip: framing badge + 360° orbit hint
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
            ) {
                Text(
                    text = "$presetLabel  •  ${rigState.cameraOrbitYawDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f),
            ) {
                Text(
                    text = strings.hudOrbitHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun TelemetryReadout(
    label: String,
    value: String,
    subValue: String,
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ViewportOverlayIconButton(
    onClick: () -> Unit,
    active: Boolean,
    contentDescription: String,
    testTag: String,
    content: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
                    else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.70f),
                )
                .border(
                    1.dp,
                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    RoundedCornerShape(10.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.LocalContentColor.let {
                androidx.compose.runtime.CompositionLocalProvider(
                    it provides if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    content()
                }
            }
        }
    }
}
