package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.FaceIdentityAnalyzer
import com.example.ai.LocalPlaceholderIdentityAnalyzer
import com.example.model.AppLanguage
import com.example.model.AvatarRigState
import com.example.model.BlinkCommand
import com.example.model.BlinkRequestType
import com.example.model.CameraPreset
import com.example.model.EyeControlMode
import com.example.model.IdentityAnalysisState
import com.example.model.PhotoAngle
import com.example.model.RigTelemetry
import com.example.model.SpeedPreset
import com.example.model.StudioTab
import com.example.model.UploadedPhotoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

class AvatarStudioViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val analyzer: FaceIdentityAnalyzer = LocalPlaceholderIdentityAnalyzer()
    private val blinkSeq = AtomicLong(1L)
    private val zoomSeq = AtomicLong(1L)
    private val resetSeq = AtomicLong(1L)

    private val _language = MutableStateFlow(AppLanguage.BENGALI)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _activeTab = MutableStateFlow(StudioTab.MOTION)
    val activeTab: StateFlow<StudioTab> = _activeTab.asStateFlow()

    private val _rigState = MutableStateFlow(AvatarRigState())
    val rigState: StateFlow<AvatarRigState> = _rigState.asStateFlow()

    private val _zoomPulse = MutableStateFlow(0L to 0f)
    val zoomPulse: StateFlow<Pair<Long, Float>> = _zoomPulse.asStateFlow()

    private val _photos = MutableStateFlow<Map<PhotoAngle, UploadedPhotoInfo>>(emptyMap())
    val photos: StateFlow<Map<PhotoAngle, UploadedPhotoInfo>> = _photos.asStateFlow()

    private val _photoBitmaps = MutableStateFlow<Map<PhotoAngle, Bitmap>>(emptyMap())
    val photoBitmaps: StateFlow<Map<PhotoAngle, Bitmap>> = _photoBitmaps.asStateFlow()

    private val _analysisState = MutableStateFlow<IdentityAnalysisState>(IdentityAnalysisState.Idle)
    val analysisState: StateFlow<IdentityAnalysisState> = _analysisState.asStateFlow()

    private val _showIntegrationDialog = MutableStateFlow(false)
    val showIntegrationDialog: StateFlow<Boolean> = _showIntegrationDialog.asStateFlow()

    private val _viewportExpanded = MutableStateFlow(false)
    val viewportExpanded: StateFlow<Boolean> = _viewportExpanded.asStateFlow()

    fun toggleLanguage() {
        _language.update {
            if (it == AppLanguage.BENGALI) AppLanguage.ENGLISH else AppLanguage.BENGALI
        }
    }

    fun selectTab(tab: StudioTab) {
        _activeTab.value = tab
    }

    fun setShowIntegrationDialog(show: Boolean) {
        _showIntegrationDialog.value = show
    }

    fun toggleViewportExpanded() {
        _viewportExpanded.update { !it }
    }

    // --- Precision 5% Head Rotation Controls ---

    /**
     * Exact 5% increment stepping. Multiple rapid clicks cleanly accumulate into targetYawPercent
     * while the GL renderer's critically damped spring keeps motion silky smooth.
     */
    fun stepYaw(deltaPercent: Int = 5) {
        _rigState.update { state ->
            state.copy(targetYawPercent = (state.targetYawPercent + deltaPercent).coerceIn(-100, 100))
        }
    }

    fun setYawPercent(percent: Int) {
        val snapped = (percent.coerceIn(-100, 100))
        _rigState.update { it.copy(targetYawPercent = snapped) }
    }

    fun lookFront() {
        _rigState.update { it.copy(targetYawPercent = 0, targetPitchPercent = 0) }
    }

    fun stepPitch(deltaPercent: Int) {
        _rigState.update { state ->
            state.copy(targetPitchPercent = (state.targetPitchPercent + deltaPercent).coerceIn(-100, 100))
        }
    }

    fun setPitchPercent(percent: Int) {
        _rigState.update { it.copy(targetPitchPercent = percent.coerceIn(-100, 100)) }
    }

    fun setMaxYawDegrees(degrees: Float) {
        _rigState.update { it.copy(maxYawDegrees = degrees.coerceIn(20f, 90f)) }
    }

    fun setSpeedPreset(preset: SpeedPreset) {
        _rigState.update {
            it.copy(
                speedPreset = preset,
                movementDurationMs = preset.defaultDurationMs,
            )
        }
    }

    fun setMovementDurationMs(durationMs: Int) {
        val clamped = durationMs.coerceIn(150, 2000)
        val matchedPreset = when {
            clamped >= 700 -> SpeedPreset.SLOW
            clamped <= 260 -> SpeedPreset.FAST
            else -> SpeedPreset.NORMAL
        }
        _rigState.update {
            it.copy(
                movementDurationMs = clamped,
                speedPreset = matchedPreset,
            )
        }
    }

    fun headReset() {
        _rigState.update {
            it.copy(
                targetYawPercent = 0,
                targetPitchPercent = 0,
                eyeMode = EyeControlMode.AUTO_IDLE,
                speedPreset = SpeedPreset.NORMAL,
                movementDurationMs = SpeedPreset.NORMAL.defaultDurationMs,
            )
        }
    }

    // --- Synchronized Both-Eyes Blink Controls ---

    fun triggerSingleBlink() {
        _rigState.update {
            it.copy(
                eyeMode = if (it.eyeMode == EyeControlMode.HOLD_CLOSED) EyeControlMode.AUTO_IDLE else it.eyeMode,
                blinkCommand = BlinkCommand(blinkSeq.incrementAndGet(), BlinkRequestType.SINGLE),
            )
        }
    }

    fun triggerDoubleBlink() {
        _rigState.update {
            it.copy(
                eyeMode = if (it.eyeMode == EyeControlMode.HOLD_CLOSED) EyeControlMode.AUTO_IDLE else it.eyeMode,
                blinkCommand = BlinkCommand(blinkSeq.incrementAndGet(), BlinkRequestType.DOUBLE),
            )
        }
    }

    fun setEyesOpen() {
        _rigState.update { it.copy(eyeMode = EyeControlMode.HOLD_OPEN) }
    }

    fun setEyesClose() {
        _rigState.update { it.copy(eyeMode = EyeControlMode.HOLD_CLOSED) }
    }

    fun setEyeAutoMode() {
        _rigState.update { it.copy(eyeMode = EyeControlMode.AUTO_IDLE) }
    }

    fun setBlinkSpeed(speed: Float) {
        _rigState.update { it.copy(blinkSpeed = speed.coerceIn(0.5f, 2.5f)) }
    }

    fun setBlinkDurationMs(durationMs: Int) {
        _rigState.update { it.copy(blinkDurationMs = durationMs.coerceIn(60, 450)) }
    }

    // --- Camera Controls ---

    fun setCameraPreset(preset: CameraPreset) {
        _rigState.update {
            it.copy(
                cameraPreset = preset,
                cameraResetToken = resetSeq.incrementAndGet(),
            )
        }
    }

    fun zoomIn() {
        _zoomPulse.value = zoomSeq.incrementAndGet() to -0.18f
    }

    fun zoomOut() {
        _zoomPulse.value = zoomSeq.incrementAndGet() to +0.18f
    }

    fun toggleAutoOrbit360() {
        _rigState.update { it.copy(autoOrbit360 = !it.autoOrbit360) }
    }

    fun resetCamera() {
        _rigState.update {
            it.copy(
                autoOrbit360 = false,
                cameraResetToken = resetSeq.incrementAndGet(),
            )
        }
    }

    fun togglePhotoProjection() {
        _rigState.update { it.copy(photoProjectionEnabled = !it.photoProjectionEnabled) }
    }

    fun toggleWireframe() {
        _rigState.update { it.copy(wireframeEnabled = !it.wireframeEnabled) }
    }

    fun toggleRigGizmo() {
        _rigState.update { it.copy(rigGizmoEnabled = !it.rigGizmoEnabled) }
    }

    fun toggleFacialHairStubble() {
        _rigState.update { it.copy(showFacialHairStubble = !it.showFacialHairStubble) }
    }

    fun onTelemetryUpdate(telemetry: RigTelemetry) {
        _rigState.update {
            it.copy(
                liveYawPercent = telemetry.yawPercent,
                livePitchPercent = telemetry.pitchPercent,
                liveYawDegrees = telemetry.yawDegrees,
                livePitchDegrees = telemetry.pitchDegrees,
                liveBlinkProgress = telemetry.blinkProgress,
                cameraOrbitYawDeg = telemetry.orbitYawDeg,
                cameraOrbitPitchDeg = telemetry.orbitPitchDeg,
                zoomMultiplier = telemetry.zoomMultiplier,
            )
        }
    }

    // --- 3-View Photo Upload & Local Identity Analysis ---

    fun onPhotoSelected(angle: PhotoAngle, uri: Uri) {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                loadOrientedDownscaledBitmap(uri, maxSize = 768)
            } ?: return@launch

            val (skinRgb, hairRgb) = withContext(Dispatchers.Default) {
                analyzer.sampleNaturalTones(loaded)
            }

            val info = UploadedPhotoInfo(
                angle = angle,
                uri = uri,
                width = loaded.width,
                height = loaded.height,
                sampledSkinRgb = skinRgb,
                sampledHairRgb = hairRgb,
            )

            _photos.update { it + (angle to info) }
            _photoBitmaps.update { it + (angle to loaded) }

            // Immediately reflect authentic skin tone & enable live projection preview!
            _rigState.update { state ->
                val activeSkin = if (angle == PhotoAngle.FRONT || _photos.value.size == 1) skinRgb else state.skinTone
                val activeHair = if (angle == PhotoAngle.FRONT || _photos.value.size == 1) hairRgb else state.hairTone
                state.copy(
                    skinTone = activeSkin,
                    hairTone = activeHair,
                    photoProjectionEnabled = true,
                )
            }
            _analysisState.value = IdentityAnalysisState.Idle
        }
    }

    fun removePhoto(angle: PhotoAngle) {
        _photos.update { it - angle }
        _photoBitmaps.update { it - angle }
        if (_photos.value.isEmpty()) {
            _analysisState.value = IdentityAnalysisState.Idle
        }
    }

    fun analyzePhotosAndBuildAvatar() {
        val currentPhotos = _photos.value
        val currentBitmaps = _photoBitmaps.value
        if (currentPhotos.isEmpty() || currentBitmaps.isEmpty()) {
            _analysisState.value = IdentityAnalysisState.Error(
                messageEn = "Please upload at least one photo (Front, Left, or Right).",
                messageBn = "প্রথমে অন্তত একটি ছবি (সামনে, বাম বা ডান) আপলোড করুন।",
            )
            return
        }

        viewModelScope.launch {
            _analysisState.value = IdentityAnalysisState.Analyzing
            try {
                val result = analyzer.analyzeIdentity(currentPhotos, currentBitmaps)
                _rigState.update {
                    it.copy(
                        skinTone = result.skinTone,
                        hairTone = result.hairTone,
                        photoProjectionEnabled = true,
                    )
                }
                _analysisState.value = IdentityAnalysisState.Completed(result)
            } catch (e: Exception) {
                _analysisState.value = IdentityAnalysisState.Error(
                    messageEn = e.localizedMessage ?: "Local image analysis failed.",
                    messageBn = e.localizedMessage ?: "ছবি বিশ্লেষণে সমস্যা হয়েছে।",
                )
            }
        }
    }

    private fun loadOrientedDownscaledBitmap(uri: Uri, maxSize: Int): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        return try {
            // 1. Read bounds only first
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxSize * 2 || bounds.outHeight / sampleSize > maxSize * 2) {
                sampleSize *= 2
            }

            // 2. Decode downscaled bitmap
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            // 3. Apply EXIF orientation so phone portraits are always upright
            val rotationDeg = try {
                resolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }

            val oriented = if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }

            // 4. Final cap to maxSize on longest edge for OpenGL texture speed & safety
            val maxDim = maxOf(oriented.width, oriented.height)
            if (maxDim > maxSize) {
                val scale = maxSize.toFloat() / maxDim.toFloat()
                val nw = (oriented.width * scale).toInt().coerceAtLeast(1)
                val nh = (oriented.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(oriented, nw, nh, true).also {
                    if (it !== oriented) oriented.recycle()
                }
            } else {
                oriented
            }
        } catch (_: Exception) {
            null
        }
    }
}
