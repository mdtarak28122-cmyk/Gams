package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.AvatarRigState
import com.example.model.IdentityAnalysisState
import com.example.model.PhotoAngle
import com.example.model.UploadedPhotoInfo
import com.example.ui.strings.StudioStrings
import com.example.ui.theme.AmberNotice
import com.example.ui.theme.EmeraldLive

@Composable
fun PhotosIdentityTab(
    rigState: AvatarRigState,
    language: AppLanguage,
    strings: StudioStrings,
    photos: Map<PhotoAngle, UploadedPhotoInfo>,
    photoBitmaps: Map<PhotoAngle, Bitmap>,
    analysisState: IdentityAnalysisState,
    onPhotoSelected: (PhotoAngle, Uri) -> Unit,
    onRemovePhoto: (PhotoAngle) -> Unit,
    onAnalyzeAndBuild: () -> Unit,
    onOpenIntegrationInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingAngle by remember { mutableStateOf(PhotoAngle.FRONT) }

    // Zero-permission Android Photo Picker (Play Policy compliant!)
    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onPhotoSelected(pendingAngle, uri)
        }
    }

    fun launchPicker(angle: PhotoAngle) {
        pendingAngle = angle
        pickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Honest Integration Notice Banner (Firebase declined -> local placeholder mode)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, AmberNotice.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = AmberNotice,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = strings.firebaseNoticeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = AmberNotice,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = strings.firebaseNoticeBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenIntegrationInfo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_integration_requirements_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AmberNotice.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberNotice),
                ) {
                    Text(
                        text = strings.openIntegrationReqBtn,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 3-View Photo Upload Cards (Front / Left / Right)
        StudioCard(
            title = strings.photosTitle,
            trailing = {
                Text(
                    text = "${photos.size}/3",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        ) {
            Text(
                text = strings.photosSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PhotoUploadSlotRow(
                    angle = PhotoAngle.FRONT,
                    label = strings.frontViewLabel,
                    info = photos[PhotoAngle.FRONT],
                    bitmap = photoBitmaps[PhotoAngle.FRONT],
                    uploadText = strings.uploadPhotoBtn,
                    replaceText = strings.replacePhotoBtn,
                    onPick = { launchPicker(PhotoAngle.FRONT) },
                    onRemove = { onRemovePhoto(PhotoAngle.FRONT) },
                )
                PhotoUploadSlotRow(
                    angle = PhotoAngle.LEFT,
                    label = strings.leftViewLabel,
                    info = photos[PhotoAngle.LEFT],
                    bitmap = photoBitmaps[PhotoAngle.LEFT],
                    uploadText = strings.uploadPhotoBtn,
                    replaceText = strings.replacePhotoBtn,
                    onPick = { launchPicker(PhotoAngle.LEFT) },
                    onRemove = { onRemovePhoto(PhotoAngle.LEFT) },
                )
                PhotoUploadSlotRow(
                    angle = PhotoAngle.RIGHT,
                    label = strings.rightViewLabel,
                    info = photos[PhotoAngle.RIGHT],
                    bitmap = photoBitmaps[PhotoAngle.RIGHT],
                    uploadText = strings.uploadPhotoBtn,
                    replaceText = strings.replacePhotoBtn,
                    onPick = { launchPicker(PhotoAngle.RIGHT) },
                    onRemove = { onRemovePhoto(PhotoAngle.RIGHT) },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Analyze & Project 3D Button
            val isAnalyzing = analysisState is IdentityAnalysisState.Analyzing
            Button(
                onClick = onAnalyzeAndBuild,
                enabled = !isAnalyzing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("analyze_build_avatar_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.analyzingBtn, style = MaterialTheme.typography.labelLarge)
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.analyzeBuildBtn, style = MaterialTheme.typography.labelLarge)
                }
            }

            // Analysis status output
            Spacer(modifier = Modifier.height(8.dp))
            when (analysisState) {
                is IdentityAnalysisState.Completed -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldLive, modifier = Modifier.size(16.dp))
                                Text(
                                    text = strings.placeholderBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberNotice,
                                )
                            }
                            Text(
                                text = if (language == AppLanguage.BENGALI) analysisState.result.summaryBn else analysisState.result.summaryEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = analysisState.result.resolutionSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                is IdentityAnalysisState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (language == AppLanguage.BENGALI) analysisState.messageBn else analysisState.messageEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                else -> Unit
            }
        }

        // Authentic Skin Tone Swatch & Identity Preservation Rules
        StudioCard(title = strings.identityPreservationTitle) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            Color(
                                red = rigState.skinTone.r,
                                green = rigState.skinTone.g,
                                blue = rigState.skinTone.b,
                            )
                        )
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.skinToneSampledLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = rigState.skinTone.toHex(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                strings.identityRules.forEach { rule ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("•", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = rule,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoUploadSlotRow(
    angle: PhotoAngle,
    label: String,
    info: UploadedPhotoInfo?,
    bitmap: Bitmap?,
    uploadText: String,
    replaceText: String,
    onPick: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (bitmap != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Thumbnail preview
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.cd_photo_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Face,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (info != null) {
                    Text(
                        text = info.resolutionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldLive,
                    )
                } else {
                    Text(
                        text = "—",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (bitmap != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("remove_photo_${angle.name.lowercase()}_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_remove_photo),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            OutlinedButton(
                onClick = onPick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("upload_photo_${angle.name.lowercase()}_button"),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (bitmap != null) replaceText else uploadText,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
