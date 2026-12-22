package com.example.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.engine.AvatarGLSurfaceView
import com.example.model.AppLanguage
import com.example.model.AvatarRigState
import com.example.model.IdentityAnalysisState
import com.example.model.PhotoAngle
import com.example.model.StudioTab
import com.example.model.UploadedPhotoInfo
import com.example.ui.components.CameraControlsTab
import com.example.ui.components.EyesControlsTab
import com.example.ui.components.IntegrationRequirementsDialog
import com.example.ui.components.MotionControlsTab
import com.example.ui.components.PhotosIdentityTab
import com.example.ui.components.StudioTopBar
import com.example.ui.components.ViewportHudOverlay
import com.example.ui.strings.StudioStrings
import com.example.ui.strings.studioStringsFor
import com.example.viewmodel.AvatarStudioViewModel

@Composable
fun AvatarStudioScreen(
    viewModel: AvatarStudioViewModel,
    modifier: Modifier = Modifier,
) {
    val language by viewModel.language.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val rigState by viewModel.rigState.collectAsStateWithLifecycle()
    val zoomPulse by viewModel.zoomPulse.collectAsStateWithLifecycle()
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val photoBitmaps by viewModel.photoBitmaps.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val showDialog by viewModel.showIntegrationDialog.collectAsStateWithLifecycle()
    val viewportExpanded by viewModel.viewportExpanded.collectAsStateWithLifecycle()

    val strings = studioStringsFor(language)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            StudioTopBar(
                strings = strings,
                language = language,
                onToggleLanguage = viewModel::toggleLanguage,
                onOpenIntegrationInfo = { viewModel.setShowIntegrationDialog(true) },
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val isWideStudio = maxWidth >= 720.dp

            if (isWideStudio) {
                // Tablet / Foldable / Landscape Studio: Side-by-side Split Layout
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ViewportContainer(
                        rigState = rigState,
                        strings = strings,
                        photoBitmaps = photoBitmaps,
                        zoomPulse = zoomPulse,
                        viewportExpanded = false,
                        showExpandToggle = false,
                        onTelemetry = viewModel::onTelemetryUpdate,
                        onResetCamera = viewModel::resetCamera,
                        onToggleWireframe = viewModel::toggleWireframe,
                        onToggleRigGizmo = viewModel::toggleRigGizmo,
                        onToggleExpanded = viewModel::toggleViewportExpanded,
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight(),
                    )

                    StudioInspectorPanel(
                        activeTab = activeTab,
                        onSelectTab = viewModel::selectTab,
                        rigState = rigState,
                        language = language,
                        strings = strings,
                        photos = photos,
                        photoBitmaps = photoBitmaps,
                        analysisState = analysisState,
                        viewModel = viewModel,
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                // Phone Portrait Studio: Expansive 3D Viewport Top + Docked Control Inspector Below
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                ) {
                    ViewportContainer(
                        rigState = rigState,
                        strings = strings,
                        photoBitmaps = photoBitmaps,
                        zoomPulse = zoomPulse,
                        viewportExpanded = viewportExpanded,
                        showExpandToggle = true,
                        onTelemetry = viewModel::onTelemetryUpdate,
                        onResetCamera = viewModel::resetCamera,
                        onToggleWireframe = viewModel::toggleWireframe,
                        onToggleRigGizmo = viewModel::toggleRigGizmo,
                        onToggleExpanded = viewModel::toggleViewportExpanded,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(if (viewportExpanded) 0.90f else 0.48f),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (viewportExpanded) {
                        // Compact quick strip stays handy even in expanded preview!
                        StudioTabBar(
                            activeTab = activeTab,
                            strings = strings,
                            onSelectTab = {
                                viewModel.selectTab(it)
                                viewModel.toggleViewportExpanded()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(bottom = 8.dp),
                        )
                    } else {
                        StudioInspectorPanel(
                            activeTab = activeTab,
                            onSelectTab = viewModel::selectTab,
                            rigState = rigState,
                            language = language,
                            strings = strings,
                            photos = photos,
                            photoBitmaps = photoBitmaps,
                            analysisState = analysisState,
                            viewModel = viewModel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.52f),
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        IntegrationRequirementsDialog(
            strings = strings,
            onDismiss = { viewModel.setShowIntegrationDialog(false) },
        )
    }
}

@Composable
private fun ViewportContainer(
    rigState: AvatarRigState,
    strings: StudioStrings,
    photoBitmaps: Map<PhotoAngle, Bitmap>,
    zoomPulse: Pair<Long, Float>,
    viewportExpanded: Boolean,
    showExpandToggle: Boolean,
    onTelemetry: (com.example.model.RigTelemetry) -> Unit,
    onResetCamera: () -> Unit,
    onToggleWireframe: () -> Unit,
    onToggleRigGizmo: () -> Unit,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewportDesc = stringResource(R.string.cd_viewport_3d)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .semantics { contentDescription = viewportDesc }
            .testTag("avatar_3d_viewport"),
    ) {
        AvatarGLSurfaceView(
            rigState = rigState,
            photoBitmaps = photoBitmaps,
            zoomPulse = zoomPulse,
            onTelemetry = onTelemetry,
            modifier = Modifier.fillMaxSize(),
        )
        ViewportHudOverlay(
            rigState = rigState,
            strings = strings,
            hasUploadedPhotos = photoBitmaps.isNotEmpty(),
            viewportExpanded = viewportExpanded,
            showExpandToggle = showExpandToggle,
            onResetCamera = onResetCamera,
            onToggleWireframe = onToggleWireframe,
            onToggleRigGizmo = onToggleRigGizmo,
            onToggleExpanded = onToggleExpanded,
        )
    }
}

@Composable
private fun StudioInspectorPanel(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
    rigState: AvatarRigState,
    language: AppLanguage,
    strings: StudioStrings,
    photos: Map<PhotoAngle, UploadedPhotoInfo>,
    photoBitmaps: Map<PhotoAngle, Bitmap>,
    analysisState: IdentityAnalysisState,
    viewModel: AvatarStudioViewModel,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        StudioTabBar(
            activeTab = activeTab,
            strings = strings,
            onSelectTab = onSelectTab,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            when (activeTab) {
                StudioTab.MOTION -> MotionControlsTab(
                    rigState = rigState,
                    strings = strings,
                    onStepYaw = viewModel::stepYaw,
                    onSetYawPercent = viewModel::setYawPercent,
                    onLookFront = viewModel::lookFront,
                    onStepPitch = viewModel::stepPitch,
                    onHeadReset = viewModel::headReset,
                    onSetMaxYawDegrees = viewModel::setMaxYawDegrees,
                    onSetSpeedPreset = viewModel::setSpeedPreset,
                    onSetMovementDurationMs = viewModel::setMovementDurationMs,
                )
                StudioTab.EYES -> EyesControlsTab(
                    rigState = rigState,
                    strings = strings,
                    onSingleBlink = viewModel::triggerSingleBlink,
                    onDoubleBlink = viewModel::triggerDoubleBlink,
                    onEyesOpen = viewModel::setEyesOpen,
                    onEyesClose = viewModel::setEyesClose,
                    onAutoBlink = viewModel::setEyeAutoMode,
                    onSetBlinkSpeed = viewModel::setBlinkSpeed,
                    onSetBlinkDurationMs = viewModel::setBlinkDurationMs,
                )
                StudioTab.CAMERA -> CameraControlsTab(
                    rigState = rigState,
                    strings = strings,
                    onSelectPreset = viewModel::setCameraPreset,
                    onZoomIn = viewModel::zoomIn,
                    onZoomOut = viewModel::zoomOut,
                    onToggleAutoOrbit = viewModel::toggleAutoOrbit360,
                    onResetCamera = viewModel::resetCamera,
                    onTogglePhotoProjection = viewModel::togglePhotoProjection,
                    onToggleWireframe = viewModel::toggleWireframe,
                    onToggleRigGizmo = viewModel::toggleRigGizmo,
                    onToggleFacialHair = viewModel::toggleFacialHairStubble,
                )
                StudioTab.PHOTOS -> PhotosIdentityTab(
                    rigState = rigState,
                    language = language,
                    strings = strings,
                    photos = photos,
                    photoBitmaps = photoBitmaps,
                    analysisState = analysisState,
                    onPhotoSelected = viewModel::onPhotoSelected,
                    onRemovePhoto = viewModel::removePhoto,
                    onAnalyzeAndBuild = viewModel::analyzePhotosAndBuildAvatar,
                    onOpenIntegrationInfo = { viewModel.setShowIntegrationDialog(true) },
                )
            }
        }
    }
}

@Composable
private fun StudioTabBar(
    activeTab: StudioTab,
    strings: StudioStrings,
    onSelectTab: (StudioTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StudioTabButton(
                label = strings.tabMotion,
                icon = Icons.Rounded.ControlCamera,
                selected = activeTab == StudioTab.MOTION,
                onClick = { onSelectTab(StudioTab.MOTION) },
                testTag = "tab_motion_button",
                modifier = Modifier.weight(1f),
            )
            StudioTabButton(
                label = strings.tabEyes,
                icon = Icons.Rounded.RemoveRedEye,
                selected = activeTab == StudioTab.EYES,
                onClick = { onSelectTab(StudioTab.EYES) },
                testTag = "tab_eyes_button",
                modifier = Modifier.weight(1f),
            )
            StudioTabButton(
                label = strings.tabCamera,
                icon = Icons.Rounded.CameraAlt,
                selected = activeTab == StudioTab.CAMERA,
                onClick = { onSelectTab(StudioTab.CAMERA) },
                testTag = "tab_camera_button",
                modifier = Modifier.weight(1f),
            )
            StudioTabButton(
                label = strings.tabPhotos,
                icon = Icons.Rounded.AddPhotoAlternate,
                selected = activeTab == StudioTab.PHOTOS,
                onClick = { onSelectTab(StudioTab.PHOTOS) },
                testTag = "tab_photos_button",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StudioTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
