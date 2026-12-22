package com.example.model

import android.net.Uri
import androidx.compose.runtime.Immutable

enum class AppLanguage {
    BENGALI,
    ENGLISH,
}

enum class StudioTab {
    MOTION,
    EYES,
    CAMERA,
    PHOTOS,
}

enum class SpeedPreset(val defaultDurationMs: Int) {
    SLOW(900),
    NORMAL(420),
    FAST(180),
}

enum class CameraPreset(
    val targetY: Float,
    val distance: Float,
    val defaultPitchDeg: Float,
) {
    PORTRAIT(targetY = 1.52f, distance = 0.78f, defaultPitchDeg = 3f),
    HALF_BODY(targetY = 1.28f, distance = 1.52f, defaultPitchDeg = 4f),
    FULL_BODY(targetY = 0.88f, distance = 2.95f, defaultPitchDeg = 8f),
}

enum class EyeControlMode {
    AUTO_IDLE,
    HOLD_OPEN,
    HOLD_CLOSED,
}

enum class BlinkRequestType {
    NONE,
    SINGLE,
    DOUBLE,
}

data class BlinkCommand(
    val id: Long,
    val type: BlinkRequestType,
)

enum class PhotoAngle {
    FRONT,
    LEFT,
    RIGHT,
}

@Immutable
data class RgbColor(
    val r: Float,
    val g: Float,
    val b: Float,
) {
    fun toHex(): String {
        val ri = (r.coerceIn(0f, 1f) * 255f).toInt()
        val gi = (g.coerceIn(0f, 1f) * 255f).toInt()
        val bi = (b.coerceIn(0f, 1f) * 255f).toInt()
        return "#%02X%02X%02X".format(ri, gi, bi)
    }

    companion object {
        // Warm natural neutral studio default skin tone
        val DEFAULT_SKIN = RgbColor(0.76f, 0.58f, 0.46f)
        val DEFAULT_HAIR = RgbColor(0.11f, 0.09f, 0.08f)
    }
}

@Immutable
data class UploadedPhotoInfo(
    val angle: PhotoAngle,
    val uri: Uri,
    val width: Int,
    val height: Int,
    val sampledSkinRgb: RgbColor?,
    val sampledHairRgb: RgbColor?,
) {
    val resolutionLabel: String
        get() = "${width}×${height}"
}

@Immutable
data class IdentityAnalysisResult(
    val analyzedPhotoCount: Int,
    val skinTone: RgbColor,
    val hairTone: RgbColor,
    val resolutionSummary: String,
    val isProjectionReady: Boolean,
    val isPlaceholderMode: Boolean,
    val summaryEn: String,
    val summaryBn: String,
)

sealed interface IdentityAnalysisState {
    data object Idle : IdentityAnalysisState
    data object Analyzing : IdentityAnalysisState
    data class Completed(val result: IdentityAnalysisResult) : IdentityAnalysisState
    data class Error(val messageEn: String, val messageBn: String) : IdentityAnalysisState
}

@Immutable
data class AvatarRigState(
    // Head rotation precision control: -100% (Left) .. 0% (Front) .. +100% (Right)
    val targetYawPercent: Int = 0,
    val targetPitchPercent: Int = 0,
    val liveYawPercent: Float = 0f,
    val livePitchPercent: Float = 0f,
    val liveYawDegrees: Float = 0f,
    val livePitchDegrees: Float = 0f,
    val maxYawDegrees: Float = 60f,
    val maxPitchDegrees: Float = 32f,

    // Movement timing
    val speedPreset: SpeedPreset = SpeedPreset.NORMAL,
    val movementDurationMs: Int = SpeedPreset.NORMAL.defaultDurationMs,

    // Synchronized bilateral eye blink control
    val eyeMode: EyeControlMode = EyeControlMode.AUTO_IDLE,
    val blinkCommand: BlinkCommand = BlinkCommand(0L, BlinkRequestType.NONE),
    val liveBlinkProgress: Float = 0f,
    val blinkSpeed: Float = 1.0f, // 0.5x .. 2.5x
    val blinkDurationMs: Int = 110, // Closed hold duration 60..450ms

    // Camera & framing
    val cameraPreset: CameraPreset = CameraPreset.PORTRAIT,
    val zoomMultiplier: Float = 1.0f,
    val cameraOrbitYawDeg: Float = 0f,
    val cameraOrbitPitchDeg: Float = CameraPreset.PORTRAIT.defaultPitchDeg,
    val autoOrbit360: Boolean = false,
    val cameraResetToken: Long = 0L,

    // Appearance & viewport diagnostics
    val skinTone: RgbColor = RgbColor.DEFAULT_SKIN,
    val hairTone: RgbColor = RgbColor.DEFAULT_HAIR,
    val photoProjectionEnabled: Boolean = true,
    val wireframeEnabled: Boolean = false,
    val rigGizmoEnabled: Boolean = false,
    val showFacialHairStubble: Boolean = false,
)

@Immutable
data class RigTelemetry(
    val yawPercent: Float,
    val pitchPercent: Float,
    val yawDegrees: Float,
    val pitchDegrees: Float,
    val blinkProgress: Float,
    val orbitYawDeg: Float,
    val orbitPitchDeg: Float,
    val zoomMultiplier: Float,
)
