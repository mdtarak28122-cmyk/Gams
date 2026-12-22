package com.example.engine

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.model.AvatarRigState
import com.example.model.BlinkRequestType
import com.example.model.EyeControlMode
import com.example.model.PhotoAngle
import com.example.model.RigTelemetry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hardware-accelerated OpenGL ES 2.0 studio renderer for AI 3D Human Avatar Studio.
 * Features:
 * - Critically damped spring head bone rig (smooth 5% increments even under rapid clicking)
 * - Synchronized bilateral eyelid morph animation (Single, Double, Open, Close, Auto Idle)
 * - Multi-view Front/Left/Right photo projection shader locked to head-local coordinates
 * - 3-point studio lighting + corneal specular eye glints + radial dark backdrop
 * - 360° camera orbit, pinch zoom, Portrait/Half Body/Full Body smooth framing
 */
class AvatarGLRenderer(
    private val onTelemetry: (RigTelemetry) -> Unit,
) : GLSurfaceView.Renderer {

    // --- Shaders ---
    private val bgVertexShader = """
        attribute vec2 aPos;
        varying vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.9999, 1.0);
        }
    """.trimIndent()

    private val bgFragmentShader = """
        precision mediump float;
        varying vec2 vUv;
        void main() {
            vec2 c = vUv - vec2(0.5, 0.54);
            float dist = length(c * vec2(1.05, 1.32));
            vec3 innerCol = vec3(0.095, 0.145, 0.235);
            vec3 outerCol = vec3(0.025, 0.040, 0.072);
            vec3 col = mix(innerCol, outerCol, smoothstep(0.0, 0.92, dist));
            // Subtle horizon studio sweep
            float glow = exp(-pow((vUv.y - 0.18) * 5.2, 2.0)) * 0.045;
            col += vec3(0.10, 0.45, 0.58) * glow;
            gl_FragColor = vec4(col, 1.0);
        }
    """.trimIndent()

    private val meshVertexShader = """
        uniform mat4 uMvp;
        uniform mat4 uModel;
        attribute vec3 aPos;
        attribute vec3 aNormal;
        attribute vec2 aUv;
        varying vec3 vWorldPos;
        varying vec3 vWorldNormal;
        varying vec3 vLocalPos;
        varying vec3 vLocalNormal;
        varying vec2 vUv;
        void main() {
            vec4 worldPos = uModel * vec4(aPos, 1.0);
            vWorldPos = worldPos.xyz;
            vWorldNormal = normalize(mat3(uModel) * aNormal);
            vLocalPos = aPos;
            vLocalNormal = normalize(aNormal);
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """.trimIndent()

    private val meshFragmentShader = """
        precision mediump float;
        uniform vec3 uBaseColor;
        uniform vec3 uCamPos;
        uniform float uRoughness;
        uniform int uMaterialType;
        uniform int uUseProjection;
        uniform int uHasFront;
        uniform int uHasLeft;
        uniform int uHasRight;
        uniform sampler2D uTexFront;
        uniform sampler2D uTexLeft;
        uniform sampler2D uTexRight;
        varying vec3 vWorldPos;
        varying vec3 vWorldNormal;
        varying vec3 vLocalPos;
        varying vec3 vLocalNormal;
        varying vec2 vUv;

        vec3 sampleMultiViewFace(vec3 baseCol) {
            vec3 n = normalize(vLocalNormal);
            // Head mesh centered around (0, 0.114, 0.002)
            float ly = (vLocalPos.y - 0.114) / 0.114;
            float lx = vLocalPos.x / 0.086;
            float lz = (vLocalPos.z - 0.002) / 0.098;

            // Project cleanly onto front/left/right portrait planes
            vec2 uvFront = vec2(lx * 0.44 + 0.5, 0.5 - ly * 0.45);
            vec2 uvLeft  = vec2(lz * 0.46 + 0.5, 0.5 - ly * 0.45);
            vec2 uvRight = vec2(-lz * 0.46 + 0.5, 0.5 - ly * 0.45);

            float wFront = smoothstep(0.18, 0.68, n.z) * float(uHasFront);
            float wLeft  = smoothstep(0.25, 0.72, -n.x) * float(uHasLeft);
            float wRight = smoothstep(0.25, 0.72, n.x) * float(uHasRight);

            // Fade smoothly off back of cranium & very top hair line so hair cap looks cohesive
            float faceMask = smoothstep(-0.22, 0.18, n.z + abs(n.x) * 0.55) * (1.0 - smoothstep(0.76, 0.96, ly));
            float wSum = wFront + wLeft + wRight;
            if (wSum < 0.01) {
                return baseCol;
            }
            vec3 blended = vec3(0.0);
            if (uHasFront == 1) {
                blended += texture2D(uTexFront, clamp(uvFront, 0.02, 0.98)).rgb * wFront;
            }
            if (uHasLeft == 1) {
                blended += texture2D(uTexLeft, clamp(uvLeft, 0.02, 0.98)).rgb * wLeft;
            }
            if (uHasRight == 1) {
                blended += texture2D(uTexRight, clamp(uvRight, 0.02, 0.98)).rgb * wRight;
            }
            blended /= wSum;
            float mixAmt = clamp(wSum, 0.0, 1.0) * faceMask * 0.88;
            return mix(baseCol, blended, mixAmt);
        }

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(uCamPos - vWorldPos);

            vec3 albedo = uBaseColor;
            if (uMaterialType == 0 && uUseProjection == 1) {
                albedo = sampleMultiViewFace(albedo);
            }

            // Subtle radial gradient on pedestal
            if (uMaterialType == 10) {
                float r = length(vWorldPos.xz);
                float edge = smoothstep(0.56, 0.12, r);
                albedo = mix(vec3(0.035, 0.055, 0.095), vec3(0.09, 0.135, 0.215), edge);
            }

            // Studio 3-point lighting
            vec3 keyDir  = normalize(vec3(0.58, 0.72, 0.78));
            vec3 fillDir = normalize(vec3(-0.75, 0.25, 0.45));
            vec3 rimDir  = normalize(vec3(-0.25, 0.55, -0.88));

            // Hemisphere ambient
            float hemi = N.y * 0.5 + 0.5;
            vec3 ambient = mix(vec3(0.09, 0.10, 0.14), vec3(0.22, 0.26, 0.33), hemi);

            // Soft wrap diffuse for natural skin scattering
            float wrap = (uMaterialType == 0 || uMaterialType == 1 || uMaterialType == 6) ? 0.32 : 0.05;
            float diffKey  = max((dot(N, keyDir) + wrap) / (1.0 + wrap), 0.0);
            float diffFill = max((dot(N, fillDir) + wrap * 0.5) / (1.0 + wrap * 0.5), 0.0);

            vec3 keyColor  = vec3(1.00, 0.96, 0.91) * 0.92;
            vec3 fillColor = vec3(0.62, 0.76, 0.98) * 0.34;

            // Specular highlight (Blinn-Phong)
            vec3 HKey = normalize(keyDir + V);
            float shininess = mix(96.0, 10.0, clamp(uRoughness, 0.02, 0.98));
            float specStrength = (uMaterialType == 3 || uMaterialType == 4 || uMaterialType == 5) ? 0.95 :
                                 (uMaterialType == 6 ? 0.28 :
                                 (uMaterialType == 0 || uMaterialType == 1 ? 0.18 : 0.12));
            float spec = pow(max(dot(N, HKey), 0.0), shininess) * specStrength;

            // Rim Fresnel edge light for crisp dark studio separation
            float fresnel = pow(max(1.0 - max(dot(N, V), 0.0), 0.0), 3.0);
            float rimMask = max(dot(N, rimDir) * 0.65 + 0.35, 0.0);
            vec3 rimColor = vec3(0.18, 0.76, 0.90) * fresnel * rimMask * 0.52;

            // Warm subtle subsurface blush on skin grazing angle
            vec3 sss = vec3(0.0);
            if (uMaterialType == 0 || uMaterialType == 1) {
                sss = vec3(0.14, 0.04, 0.025) * fresnel * diffKey * 0.55;
            }

            vec3 color = albedo * (ambient + keyColor * diffKey + fillColor * diffFill) +
                         keyColor * spec + rimColor + sss;

            // Subtle crisp studio corneal glint on pupils/iris
            if (uMaterialType == 4 || uMaterialType == 5) {
                vec3 glintDir = normalize(vec3(0.32, 0.44, 0.84));
                float glint = smoothstep(0.985, 0.996, dot(N, glintDir));
                color += vec3(0.92, 0.97, 1.0) * glint * 0.85;
            }

            // Gentle alpha fade for subtle facial hair overlay
            float alpha = (uMaterialType == 11) ? 0.34 : 1.0;

            gl_FragColor = vec4(color, alpha);
        }
    """.trimIndent()

    private val lineVertexShader = """
        uniform mat4 uMvp;
        attribute vec3 aPos;
        void main() {
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """.trimIndent()

    private val lineFragmentShader = """
        precision mediump float;
        uniform vec4 uColor;
        void main() {
            gl_FragColor = uColor;
        }
    """.trimIndent()

    // --- GL Handles ---
    private var bgProgram = 0
    private var meshProgram = 0
    private var lineProgram = 0
    private var bgQuadBuffer: FloatBuffer? = null
    private var degreeTickBuffer: FloatBuffer? = null
    private var rigGizmoBuffer: FloatBuffer? = null
    private var assets: HumanAvatarGeometry.AvatarAssetBundle? = null

    // Textures for Front / Left / Right real uploaded photos
    private val textureIds = IntArray(3)
    private val hasTexture = BooleanArray(3)
    private val pendingBitmaps = ConcurrentHashMap<PhotoAngle, Bitmap?>()
    private val removedAngles = ConcurrentHashMap.newKeySet<PhotoAngle>()

    // --- Matrices ---
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val headMatrix = FloatArray(16)
    private val eyelidMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    // --- Live State mirrored from ViewModel ---
    @Volatile
    private var targetState: AvatarRigState = AvatarRigState()

    @Volatile
    private var lastHandledBlinkCmdId: Long = 0L

    @Volatile
    private var lastHandledResetToken: Long = 0L

    // --- Smoothly interpolated runtime rig state (render thread only) ---
    private var curYawDeg = 0f
    private var curYawVel = 0f
    private var curPitchDeg = 0f
    private var curPitchVel = 0f

    // Camera orbit / framing runtime values
    private var targetCamOrbitYaw = 0f
    private var targetCamOrbitPitch = 3f
    private var targetZoomMult = 1.0f
    private var curCamOrbitYaw = 0f
    private var curCamOrbitPitch = 3f
    private var curCamTargetY = 1.52f
    private var curCamDist = 0.78f
    private var curZoomMult = 1.0f

    // Bilateral Blink State Machine (SINGLE unified morph weight for BOTH eyes!)
    private enum class BlinkPhase { OPEN, CLOSING, HOLDING, OPENING, PAUSE_BETWEEN }
    private var blinkPhase = BlinkPhase.OPEN
    private var blinkPhaseElapsed = 0f
    private var blinkRemainingCount = 0
    private var curBlinkAmount = 0f // 0 = wide open, 1 = fully closed
    private var nextAutoBlinkSec = 3.6f

    // Timing & telemetry throttling
    private var lastFrameNano = 0L
    private var lastTelemetryNano = 0L
    private var idleBreathPhase = 0f

    fun updateState(state: AvatarRigState) {
        targetState = state
        if (state.cameraResetToken != lastHandledResetToken) {
            lastHandledResetToken = state.cameraResetToken
            targetCamOrbitYaw = 0f
            targetCamOrbitPitch = state.cameraPreset.defaultPitchDeg
            targetZoomMult = 1.0f
        }
        if (state.blinkCommand.id != lastHandledBlinkCmdId && state.blinkCommand.type != BlinkRequestType.NONE) {
            lastHandledBlinkCmdId = state.blinkCommand.id
            blinkRemainingCount = if (state.blinkCommand.type == BlinkRequestType.DOUBLE) 2 else 1
            blinkPhase = BlinkPhase.CLOSING
            blinkPhaseElapsed = 0f
        }
    }

    fun applyOrbitDelta(dxDeg: Float, dyDeg: Float) {
        // Wrap yaw cleanly across full 360°
        targetCamOrbitYaw = ((targetCamOrbitYaw + dxDeg) % 360f + 360f) % 360f
        targetCamOrbitPitch = (targetCamOrbitPitch + dyDeg).coerceIn(-28f, 48f)
    }

    fun applyPinchZoom(scaleFactor: Float) {
        // Pinch out enlarges avatar (smaller distance multiplier)
        targetZoomMult = (targetZoomMult / scaleFactor).coerceIn(0.45f, 2.2f)
    }

    fun adjustZoomBy(delta: Float) {
        targetZoomMult = (targetZoomMult + delta).coerceIn(0.45f, 2.2f)
    }

    fun setPhotoBitmap(angle: PhotoAngle, bitmap: Bitmap?) {
        if (bitmap == null) {
            pendingBitmaps.remove(angle)
            removedAngles.add(angle)
        } else {
            removedAngles.remove(angle)
            pendingBitmaps[angle] = bitmap
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.03f, 0.045f, 0.08f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDisable(GLES20.GL_CULL_FACE) // Safe for eyelid shells & hair caps

        bgProgram = createProgram(bgVertexShader, bgFragmentShader)
        meshProgram = createProgram(meshVertexShader, meshFragmentShader)
        lineProgram = createProgram(lineVertexShader, lineFragmentShader)

        bgQuadBuffer = floatBufferOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )

        val bundle = HumanAvatarGeometry.buildAll()
        assets = bundle
        degreeTickBuffer = floatBufferOf(*bundle.degreeTickVertices)

        // Head Bone Rig axis gizmo: X (right), Y (up), Z (forward look axis)
        rigGizmoBuffer = floatBufferOf(
            0f, 0f, 0f, 0.16f, 0f, 0f,
            0f, 0f, 0f, 0f, 0.24f, 0f,
            0f, 0f, 0f, 0f, 0f, 0.22f,
        )

        GLES20.glGenTextures(3, textureIds, 0)
        for (i in 0..2) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIds[i])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        lastFrameNano = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 38f, aspect, 0.12f, 25f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNano) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNano = now

        val st = targetState
        processPendingTextures()
        stepHeadRigSpring(st, dt)
        stepEyeBlinkMorph(st, dt)
        stepCameraFraming(st, dt)
        idleBreathPhase += dt * 1.45f

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        drawStudioBackdrop()

        // Compute Camera View Matrix
        val dist = curCamDist * curZoomMult
        val yawRad = Math.toRadians(curCamOrbitYaw.toDouble())
        val pitchRad = Math.toRadians(curCamOrbitPitch.toDouble())
        val cosP = cos(pitchRad).toFloat()
        val camX = (sin(yawRad) * cosP * dist).toFloat()
        val camY = curCamTargetY + (sin(pitchRad) * dist).toFloat()
        val camZ = (cos(yawRad) * cosP * dist).toFloat()

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, curCamTargetY, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val bundle = assets ?: return

        // 1. Studio pedestal & 360° degree ticks
        Matrix.setIdentityM(modelMatrix, 0)
        drawMesh(bundle.pedestalMesh, modelMatrix, camX, camY, camZ, st)
        drawDegreeTicks()

        // 2. Body meshes (subtle natural breathing rise)
        val breathScaleY = 1.0f + sin(idleBreathPhase) * 0.003f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.scaleM(modelMatrix, 0, 1f, breathScaleY, 1f)
        for (m in bundle.bodyMeshes) {
            drawMesh(m, modelMatrix, camX, camY, camZ, st)
        }

        // 3. Head Bone Rig transform (anchored at Neck->Head pivot!)
        Matrix.setIdentityM(headMatrix, 0)
        Matrix.translateM(headMatrix, 0, 0f, HumanAvatarGeometry.HEAD_PIVOT_Y + sin(idleBreathPhase) * 0.0018f, HumanAvatarGeometry.HEAD_PIVOT_Z)
        // Yaw right (+%) rotates right from avatar's own perspective (toward viewer's left = -Y) or screen right (+Y)?
        // For intuitive studio control: "Right" turns the face toward viewer's right (+Y yaw rotation around +Y axis)!
        Matrix.rotateM(headMatrix, 0, curYawDeg, 0f, 1f, 0f)
        // Positive pitch looks UP (-X rotation in right-handed OpenGL coords)
        Matrix.rotateM(headMatrix, 0, -curPitchDeg, 1f, 0f, 0f)

        // Head skin (supports multi-view photo projection!)
        drawMesh(bundle.headSkinMesh, headMatrix, camX, camY, camZ, st)

        // Anatomical features (nose, lips, ears, hair cap, eyebrows)
        for (m in bundle.headFeatureMeshes) {
            drawMesh(m, headMatrix, camX, camY, camZ, st)
        }

        // Optional subtle facial hair stubble shading
        if (st.showFacialHairStubble) {
            drawMesh(bundle.facialHairMesh, headMatrix, camX, camY, camZ, st)
        }

        // Eyeballs (sclera, iris, pupil with corneal glint)
        for (m in bundle.eyeballMeshes) {
            drawMesh(m, headMatrix, camX, camY, camZ, st)
        }

        // Synchronized BILATERAL Eyelids — BOTH eyes read the EXACT SAME curBlinkAmount!
        val upperAngleDeg = -58f + curBlinkAmount * 68f // -58° tucked open -> +10° completely closed
        val lowerAngleDeg = 46f - curBlinkAmount * 52f  // +46° open below iris -> -6° closed meet upper lid
        for (m in bundle.upperEyelidMeshes) {
            System.arraycopy(headMatrix, 0, eyelidMatrix, 0, 16)
            Matrix.translateM(eyelidMatrix, 0, m.localPivot[0], m.localPivot[1], m.localPivot[2])
            Matrix.rotateM(eyelidMatrix, 0, upperAngleDeg, 1f, 0f, 0f)
            drawMesh(m, eyelidMatrix, camX, camY, camZ, st)
        }
        for (m in bundle.lowerEyelidMeshes) {
            System.arraycopy(headMatrix, 0, eyelidMatrix, 0, 16)
            Matrix.translateM(eyelidMatrix, 0, m.localPivot[0], m.localPivot[1], m.localPivot[2])
            Matrix.rotateM(eyelidMatrix, 0, lowerAngleDeg, 1f, 0f, 0f)
            drawMesh(m, eyelidMatrix, camX, camY, camZ, st)
        }

        // Optional Head Bone Rig Axis Gizmo (RGB XYZ vectors!)
        if (st.rigGizmoEnabled) {
            drawHeadBoneRigGizmo(headMatrix)
        }

        // Emit throttled telemetry (~18Hz) back to ViewModel
        if (now - lastTelemetryNano > 55_000_000L) {
            lastTelemetryNano = now
            val maxY = st.maxYawDegrees.coerceAtLeast(1f)
            val maxP = st.maxPitchDegrees.coerceAtLeast(1f)
            onTelemetry(
                RigTelemetry(
                    yawPercent = (curYawDeg / maxY) * 100f,
                    pitchPercent = (curPitchDeg / maxP) * 100f,
                    yawDegrees = curYawDeg,
                    pitchDegrees = curPitchDeg,
                    blinkProgress = curBlinkAmount,
                    orbitYawDeg = curCamOrbitYaw,
                    orbitPitchDeg = curCamOrbitPitch,
                    zoomMultiplier = curZoomMult,
                )
            )
        }
    }

    /**
     * Critically damped spring solver for ultra-smooth head rotation.
     * Rapidly clicking +5% / -5% accumulates smoothly in targetYawDeg without snapping or jerking.
     */
    private fun stepHeadRigSpring(st: AvatarRigState, dt: Float) {
        val targetYawDeg = (st.targetYawPercent / 100f) * st.maxYawDegrees
        val targetPitchDeg = (st.targetPitchPercent / 100f) * st.maxPitchDegrees

        // Map movementDurationMs (150..2000ms) to natural spring omega
        val durationSec = (st.movementDurationMs / 1000f).coerceIn(0.14f, 2.2f)
        val omega = 4.6f / durationSec // Smooth critically damped settling in ~durationSec

        val expTerm = exp(-omega * dt)

        // Yaw critically damped spring
        val diffY = curYawDeg - targetYawDeg
        val tempY = (curYawVel + omega * diffY) * dt
        curYawVel = (curYawVel - omega * tempY) * expTerm
        curYawDeg = targetYawDeg + (diffY + tempY) * expTerm

        // Pitch critically damped spring
        val diffP = curPitchDeg - targetPitchDeg
        val tempP = (curPitchVel + omega * diffP) * dt
        curPitchVel = (curPitchVel - omega * tempP) * expTerm
        curPitchDeg = targetPitchDeg + (diffP + tempP) * expTerm
    }

    private fun stepEyeBlinkMorph(st: AvatarRigState, dt: Float) {
        val speedFactor = st.blinkSpeed.coerceIn(0.4f, 3.0f)
        val closeDur = 0.085f / speedFactor
        val openDur = 0.135f / speedFactor
        val holdDur = (st.blinkDurationMs / 1000f).coerceIn(0.04f, 0.6f)
        val gapDur = 0.115f / speedFactor

        when (st.eyeMode) {
            EyeControlMode.HOLD_CLOSED -> {
                if (blinkPhase != BlinkPhase.CLOSING && blinkPhase != BlinkPhase.HOLDING && blinkPhase != BlinkPhase.OPENING) {
                    val rate = 6.5f * speedFactor
                    curBlinkAmount += (1f - curBlinkAmount) * (1f - exp(-rate * dt))
                    return
                }
            }
            EyeControlMode.HOLD_OPEN -> {
                if (blinkPhase == BlinkPhase.OPEN) {
                    val rate = 7.5f * speedFactor
                    curBlinkAmount += (0f - curBlinkAmount) * (1f - exp(-rate * dt))
                    return
                }
            }
            EyeControlMode.AUTO_IDLE -> {
                if (blinkPhase == BlinkPhase.OPEN) {
                    nextAutoBlinkSec -= dt
                    if (nextAutoBlinkSec <= 0f) {
                        blinkRemainingCount = 1
                        blinkPhase = BlinkPhase.CLOSING
                        blinkPhaseElapsed = 0f
                        nextAutoBlinkSec = Random.nextFloat() * 2.8f + 2.8f
                    }
                }
            }
        }

        if (blinkPhase != BlinkPhase.OPEN) {
            blinkPhaseElapsed += dt
            when (blinkPhase) {
                BlinkPhase.CLOSING -> {
                    val t = (blinkPhaseElapsed / closeDur).coerceIn(0f, 1f)
                    // Smooth cubic ease-in closing motion
                    curBlinkAmount = t * t * (3f - 2f * t)
                    if (t >= 1f) {
                        blinkPhase = BlinkPhase.HOLDING
                        blinkPhaseElapsed = 0f
                    }
                }
                BlinkPhase.HOLDING -> {
                    curBlinkAmount = 1f
                    if (blinkPhaseElapsed >= holdDur) {
                        blinkPhase = BlinkPhase.OPENING
                        blinkPhaseElapsed = 0f
                    }
                }
                BlinkPhase.OPENING -> {
                    val t = (blinkPhaseElapsed / openDur).coerceIn(0f, 1f)
                    // Slightly softer human ease-out opening curve
                    val eased = 1f - (1f - t).pow(2.4f)
                    curBlinkAmount = 1f - eased
                    if (t >= 1f) {
                        curBlinkAmount = 0f
                        blinkRemainingCount = (blinkRemainingCount - 1).coerceAtLeast(0)
                        if (blinkRemainingCount > 0) {
                            blinkPhase = BlinkPhase.PAUSE_BETWEEN
                            blinkPhaseElapsed = 0f
                        } else {
                            blinkPhase = BlinkPhase.OPEN
                            blinkPhaseElapsed = 0f
                        }
                    }
                }
                BlinkPhase.PAUSE_BETWEEN -> {
                    curBlinkAmount = 0f
                    if (blinkPhaseElapsed >= gapDur) {
                        blinkPhase = BlinkPhase.CLOSING
                        blinkPhaseElapsed = 0f
                    }
                }
                BlinkPhase.OPEN -> Unit
            }
        }
    }

    private fun stepCameraFraming(st: AvatarRigState, dt: Float) {
        if (st.autoOrbit360) {
            targetCamOrbitYaw = (targetCamOrbitYaw + dt * 32f) % 360f
        }
        val lerp = 1f - exp(-7.0f * dt)
        curCamTargetY += (st.cameraPreset.targetY - curCamTargetY) * lerp
        curCamDist += (st.cameraPreset.distance - curCamDist) * lerp
        curZoomMult += (targetZoomMult - curZoomMult) * lerp

        // Shortest-angle wrap interpolation for 360° camera yaw
        var dYaw = (targetCamOrbitYaw - curCamOrbitYaw) % 360f
        if (dYaw > 180f) dYaw -= 360f
        if (dYaw < -180f) dYaw += 360f
        curCamOrbitYaw = ((curCamOrbitYaw + dYaw * lerp) % 360f + 360f) % 360f
        curCamOrbitPitch += (targetCamOrbitPitch - curCamOrbitPitch) * lerp
    }

    private fun processPendingTextures() {
        for (angle in removedAngles.toList()) {
            removedAngles.remove(angle)
            hasTexture[angle.ordinal] = false
        }
        for ((angle, bmp) in pendingBitmaps.entries.toList()) {
            pendingBitmaps.remove(angle)
            if (bmp != null && !bmp.isRecycled) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIds[angle.ordinal])
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                hasTexture[angle.ordinal] = true
            }
        }
    }

    private fun drawStudioBackdrop() {
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(bgProgram)
        val posHandle = GLES20.glGetAttribLocation(bgProgram, "aPos")
        bgQuadBuffer?.let { buf ->
            buf.position(0)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, buf)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(posHandle)
        }
        GLES20.glDepthMask(true)
    }

    private fun drawMesh(
        mesh: GpuMesh,
        model: FloatArray,
        camX: Float,
        camY: Float,
        camZ: Float,
        st: AvatarRigState,
    ) {
        GLES20.glUseProgram(meshProgram)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram, "uMvp"), 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram, "uModel"), 1, false, model, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(meshProgram, "uCamPos"), camX, camY, camZ)

        // Resolve natural material color dynamically from sampled skin/hair tones
        val col = when (mesh.materialType) {
            MaterialType.SKIN_HEAD, MaterialType.SKIN_SOLID ->
                floatArrayOf(st.skinTone.r, st.skinTone.g, st.skinTone.b)
            MaterialType.HAIR, MaterialType.FACIAL_HAIR ->
                floatArrayOf(st.hairTone.r, st.hairTone.g, st.hairTone.b)
            MaterialType.LIPS ->
                floatArrayOf(
                    (st.skinTone.r * 0.78f).coerceIn(0f, 1f),
                    (st.skinTone.g * 0.56f).coerceIn(0f, 1f),
                    (st.skinTone.b * 0.54f).coerceIn(0f, 1f),
                )
            else -> mesh.baseColor
        }
        GLES20.glUniform3f(GLES20.glGetUniformLocation(meshProgram, "uBaseColor"), col[0], col[1], col[2])
        GLES20.glUniform1f(GLES20.glGetUniformLocation(meshProgram, "uRoughness"), mesh.roughness)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uMaterialType"), mesh.materialType.shaderId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uUseProjection"), if (st.photoProjectionEnabled) 1 else 0)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uHasFront"), if (hasTexture[0]) 1 else 0)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uHasLeft"), if (hasTexture[1]) 1 else 0)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uHasRight"), if (hasTexture[2]) 1 else 0)

        // Bind Front / Left / Right textures
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIds[0])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uTexFront"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIds[1])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uTexLeft"), 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureIds[2])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(meshProgram, "uTexRight"), 2)

        val stride = 8 * 4
        val posLoc = GLES20.glGetAttribLocation(meshProgram, "aPos")
        val normLoc = GLES20.glGetAttribLocation(meshProgram, "aNormal")
        val uvLoc = GLES20.glGetAttribLocation(meshProgram, "aUv")

        mesh.vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, stride, mesh.vertexBuffer)

        mesh.vertexBuffer.position(3)
        GLES20.glEnableVertexAttribArray(normLoc)
        GLES20.glVertexAttribPointer(normLoc, 3, GLES20.GL_FLOAT, false, stride, mesh.vertexBuffer)

        mesh.vertexBuffer.position(6)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, stride, mesh.vertexBuffer)

        mesh.indexBuffer.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, mesh.indexCount, GLES20.GL_UNSIGNED_SHORT, mesh.indexBuffer)

        // Optional clean wireframe overlay for inspecting head/eye topology
        if (st.wireframeEnabled && (mesh.materialType == MaterialType.SKIN_HEAD || mesh.materialType == MaterialType.CLOTH_TOP)) {
            GLES20.glUseProgram(lineProgram)
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram, "uMvp"), 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(GLES20.glGetUniformLocation(lineProgram, "uColor"), 0.13f, 0.83f, 0.93f, 0.25f)
            val lp = GLES20.glGetAttribLocation(lineProgram, "aPos")
            mesh.vertexBuffer.position(0)
            GLES20.glEnableVertexAttribArray(lp)
            GLES20.glVertexAttribPointer(lp, 3, GLES20.GL_FLOAT, false, stride, mesh.vertexBuffer)
            GLES20.glLineWidth(1.0f)
            mesh.indexBuffer.position(0)
            GLES20.glDrawElements(GLES20.GL_LINE_STRIP, mesh.indexCount, GLES20.GL_UNSIGNED_SHORT, mesh.indexBuffer)
            GLES20.glDisableVertexAttribArray(lp)
        }

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(normLoc)
        GLES20.glDisableVertexAttribArray(uvLoc)
    }

    private fun drawDegreeTicks() {
        val buf = degreeTickBuffer ?: return
        GLES20.glUseProgram(lineProgram)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram, "uMvp"), 1, false, vpMatrix, 0)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(lineProgram, "uColor"), 0.13f, 0.83f, 0.93f, 0.42f)
        val posLoc = GLES20.glGetAttribLocation(lineProgram, "aPos")
        buf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, buf)
        GLES20.glLineWidth(2.0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, buf.capacity() / 3)
        GLES20.glDisableVertexAttribArray(posLoc)
    }

    private fun drawHeadBoneRigGizmo(headModel: FloatArray) {
        val buf = rigGizmoBuffer ?: return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(lineProgram)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, headModel, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram, "uMvp"), 1, false, mvpMatrix, 0)
        val posLoc = GLES20.glGetAttribLocation(lineProgram, "aPos")
        val colorLoc = GLES20.glGetUniformLocation(lineProgram, "uColor")
        GLES20.glLineWidth(5.0f)
        GLES20.glEnableVertexAttribArray(posLoc)
        buf.position(0)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 0, buf)
        // X axis (pitch hinge) - Red
        GLES20.glUniform4f(colorLoc, 0.97f, 0.44f, 0.44f, 1.0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
        // Y axis (yaw spine) - Emerald
        GLES20.glUniform4f(colorLoc, 0.06f, 0.73f, 0.51f, 1.0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 2, 2)
        // Z axis (forward gaze) - Cyan
        GLES20.glUniform4f(colorLoc, 0.13f, 0.83f, 0.93f, 1.0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 4, 2)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun createProgram(vsCode: String, fsCode: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsCode)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsCode)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }

    private fun floatBufferOf(vararg data: Float): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
}
