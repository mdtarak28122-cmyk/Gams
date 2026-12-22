package com.example.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural anatomical 3D Human Avatar with:
 * - Hierarchical Head Bone Rig pivot at (0, 1.50, 0)
 * - Sculpted face landmarks (brow ridge, eye sockets, cheekbones, jaw, chin, nose, lips, ears)
 * - Synchronized dual eyeballs + pivoted upper/lower eyelid shells for realistic bilateral blinking
 * - Full studio body (neck, chest, shoulders, arms, hands, hips, legs, shoes) so Portrait View
 *   strictly shows head & chest while Half Body and Full Body frame naturally.
 */
object HumanAvatarGeometry {
    // World-space pivot of the Neck->Head bone joint
    const val HEAD_PIVOT_Y = 1.50f
    const val HEAD_PIVOT_Z = 0.0f

    // Head-local eye center coordinates (symmetric!)
    const val EYE_OFFSET_X = 0.032f
    const val EYE_CENTER_Y = 0.120f
    const val EYE_CENTER_Z = 0.080f
    private const val EYEBALL_RADIUS = 0.0138f
    private const val EYELID_RADIUS = 0.0156f

    class AvatarAssetBundle(
        val bodyMeshes: List<GpuMesh>,
        val headSkinMesh: GpuMesh,
        val headFeatureMeshes: List<GpuMesh>,
        val facialHairMesh: GpuMesh,
        val eyeballMeshes: List<GpuMesh>,
        val upperEyelidMeshes: List<GpuMesh>,
        val lowerEyelidMeshes: List<GpuMesh>,
        val pedestalMesh: GpuMesh,
        val degreeTickVertices: FloatArray,
    )

    fun buildAll(): AvatarAssetBundle {
        val body = buildBodyMeshes()
        val head = buildSculptedHeadMesh()
        val features = buildHeadFeatures()
        val facialHair = buildSubtleFacialHairMesh()
        val eyeballs = buildEyeballs()
        val upperLids = buildEyelidPair(isUpper = true)
        val lowerLids = buildEyelidPair(isUpper = false)
        val pedestal = buildPedestalDisc()
        val ticks = buildDegreeRingLines()

        return AvatarAssetBundle(
            bodyMeshes = body,
            headSkinMesh = head,
            headFeatureMeshes = features,
            facialHairMesh = facialHair,
            eyeballMeshes = eyeballs,
            upperEyelidMeshes = upperLids,
            lowerEyelidMeshes = lowerLids,
            pedestalMesh = pedestal,
            degreeTickVertices = ticks,
        )
    }

    private fun buildSculptedHeadMesh(): GpuMesh {
        val builder = MeshBuilder()
        val stacks = 40
        val slices = 52
        val grid = Array(stacks + 1) { ShortArray(slices + 1) }

        val rxBase = 0.084f
        val ryBase = 0.114f
        val rzBase = 0.098f
        val centerY = 0.114f
        val centerZ = 0.002f

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI.toFloat() // 0 = top of crown, PI = bottom of chin
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)

            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = (u * 2f - 1f) * PI.toFloat() // 0 = front (+Z)
                val sinTheta = sin(theta)
                val cosTheta = cos(theta)

                // Normalized sphere point
                val nx = sinPhi * sinTheta
                val ny = cosPhi
                val nz = sinPhi * cosTheta

                var x = nx * rxBase
                var y = ny * ryBase
                var z = nz * rzBase

                // --- Anatomical facial sculpting ---
                // 1. Slightly fuller occipital cranium at the back
                if (nz < 0f && ny > -0.2f) {
                    val backFactor = (-nz) * ((ny + 0.2f).coerceIn(0f, 1f))
                    z -= 0.011f * backFactor
                    x *= 1f + 0.04f * backFactor
                }

                // 2. Sculpted jawline & chin taper below cheekbones
                if (ny < 0.05f) {
                    val t = ((0.05f - ny) / 1.05f).coerceIn(0f, 1f)
                    val jawWidthScale = 1f - 0.27f * t.pow(1.45f)
                    x *= jawWidthScale
                    // Crisp chin projection anteriorly
                    if (nz > 0.1f && ny < -0.55f) {
                        val chinBell = exp(-((nx * nx) / 0.10f + ((ny + 0.80f).pow(2)) / 0.08f))
                        z += 0.011f * chinBell
                        y -= 0.004f * chinBell
                    }
                    // Subtle jaw angle sharpness around sides
                    if (ny in -0.62f..-0.18f && abs(nx) > 0.45f) {
                        val angleBell = exp(-(((ny + 0.40f).pow(2)) / 0.04f))
                        x += (if (nx > 0) 0.0055f else -0.0055f) * angleBell
                    }
                    // Pull bottom rear under-chin smoothly up toward neck
                    if (nz < 0.2f && ny < -0.62f) {
                        val tuck = ((-ny - 0.62f) / 0.38f).coerceIn(0f, 1f)
                        y += 0.018f * tuck * (1f - nz.coerceAtLeast(0f))
                    }
                }

                // 3. Subtle brow ridge above eye line
                if (nz > 0.4f) {
                    val browBell = exp(-((ny - 0.28f).pow(2) / 0.012f + (nx * nx) / 0.32f))
                    z += 0.0075f * browBell * nz
                }

                // 4. Eye sockets (left & right symmetric recesses!)
                if (nz > 0.55f) {
                    for (side in floatArrayOf(-1f, 1f)) {
                        val dx = (nx - side * 0.34f)
                        val dy = (ny - 0.07f)
                        val socketBell = exp(-(dx * dx / 0.032f + dy * dy / 0.018f))
                        z -= 0.0125f * socketBell
                    }
                }

                // 5. Zygomatic cheekbones
                if (nz > 0.1f) {
                    for (side in floatArrayOf(-1f, 1f)) {
                        val dx = nx - side * 0.58f
                        val dy = ny + 0.10f
                        val cheekBell = exp(-(dx * dx / 0.07f + dy * dy / 0.045f))
                        x += side * 0.0048f * cheekBell
                        z += 0.0050f * cheekBell
                    }
                }

                // 6. Flatten temples subtly for realistic male/neutral skull structure
                if (abs(nx) > 0.65f && ny in 0.18f..0.60f && nz > -0.1f) {
                    val templeBell = exp(-((ny - 0.38f).pow(2) / 0.05f))
                    x *= 1f - 0.05f * templeBell
                }

                // 7. Gentle forehead plane flatten
                if (nz > 0.65f && ny > 0.36f && ny < 0.78f) {
                    z -= 0.003f * (ny - 0.36f)
                }

                // Clean portrait UV mapping across the front hemisphere
                val uvU = ((theta / PI.toFloat()) * 0.5f + 0.5f).coerceIn(0f, 1f)
                val uvV = v

                grid[i][j] = builder.addVertex(x, y + centerY, z + centerZ, uvU, uvV)
            }
        }

        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = grid[i][j]
                val b = grid[i + 1][j]
                val c = grid[i + 1][j + 1]
                val d = grid[i][j + 1]
                builder.addQuad(a, b, c, d)
            }
        }

        return builder.build(
            materialType = MaterialType.SKIN_HEAD,
            baseColor = floatArrayOf(0.76f, 0.58f, 0.46f),
            roughness = 0.52f,
        )
    }

    private fun buildHeadFeatures(): List<GpuMesh> {
        val list = ArrayList<GpuMesh>()

        // 1. Sculpted Nose Bridge + Tip + Nostrils
        val nose = buildNoseMesh()
        list.add(nose)

        // 2. Sculpted Lips (Upper & Lower)
        list.add(buildLipMesh(isUpper = true))
        list.add(buildLipMesh(isUpper = false))

        // 3. Symmetric Ears (Left & Right Pinna)
        list.add(buildEarMesh(side = -1f))
        list.add(buildEarMesh(side = 1f))

        // 4. Sculpted Hair Cap (natural studio short hair volume)
        list.add(buildHairCapMesh())

        // 5. Left & Right Arched Eyebrows
        list.add(buildEyebrowMesh(side = -1f))
        list.add(buildEyebrowMesh(side = 1f))

        return list
    }

    private fun buildNoseMesh(): GpuMesh {
        val builder = MeshBuilder()
        // Multi-ring tapered bridge + rounded tip
        val rings = listOf(
            // (y, zCenter, widthX, depthZ)
            floatArrayOf(0.132f, 0.088f, 0.0085f, 0.007f),
            floatArrayOf(0.116f, 0.098f, 0.0092f, 0.011f),
            floatArrayOf(0.099f, 0.107f, 0.0108f, 0.015f),
            floatArrayOf(0.086f, 0.112f, 0.0145f, 0.016f), // tip
            floatArrayOf(0.079f, 0.103f, 0.0168f, 0.012f), // nostrils base
            floatArrayOf(0.075f, 0.091f, 0.0105f, 0.006f), // columella tuck
        )
        addLoftedTube(builder, rings, slices = 20, capTop = true, capBottom = true)

        // Subtle nostril alae spheres
        for (side in floatArrayOf(-1f, 1f)) {
            addEllipsoid(
                builder,
                cx = side * 0.012f,
                cy = 0.0825f,
                cz = 0.100f,
                rx = 0.0075f,
                ry = 0.0058f,
                rz = 0.0078f,
                stacks = 10,
                slices = 14,
            )
        }

        return builder.build(
            materialType = MaterialType.SKIN_SOLID,
            baseColor = floatArrayOf(0.75f, 0.56f, 0.44f),
            roughness = 0.46f,
        )
    }

    private fun buildLipMesh(isUpper: Boolean): GpuMesh {
        val builder = MeshBuilder()
        val yBase = if (isUpper) 0.056f else 0.0475f
        val segs = 20
        val ringPts = 12
        val grid = Array(segs + 1) { ShortArray(ringPts + 1) }

        for (i in 0..segs) {
            val t = (i.toFloat() / segs) * 2f - 1f // -1..+1
            val x = t * 0.0255f
            val taper = sqrt((1f - t * t).coerceAtLeast(0.03f))
            // Cupid's bow slight dip in middle of upper lip
            val cupid = if (isUpper) {
                -0.0014f * exp(-(t * t) / 0.03f) + 0.0016f * exp(-((abs(t) - 0.25f).pow(2)) / 0.025f)
            } else {
                -0.0012f * taper
            }
            val zCenter = 0.0885f - 0.013f * (t * t) + if (isUpper) 0.0018f else 0.0008f
            val rY = (if (isUpper) 0.0052f else 0.0062f) * taper
            val rZ = (if (isUpper) 0.0056f else 0.0064f) * taper

            for (j in 0..ringPts) {
                val ang = (j.toFloat() / ringPts) * 2f * PI.toFloat()
                val py = yBase + cupid + sin(ang) * rY
                val pz = zCenter + cos(ang) * rZ
                grid[i][j] = builder.addVertex(x, py, pz, i.toFloat() / segs, j.toFloat() / ringPts)
            }
        }
        for (i in 0 until segs) {
            for (j in 0 until ringPts) {
                builder.addQuad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
            }
        }

        return builder.build(
            materialType = MaterialType.LIPS,
            baseColor = floatArrayOf(0.58f, 0.34f, 0.31f),
            roughness = 0.42f,
        )
    }

    private fun buildEarMesh(side: Float): GpuMesh {
        val builder = MeshBuilder()
        addEllipsoid(
            builder,
            cx = side * 0.084f,
            cy = 0.114f,
            cz = -0.006f,
            rx = 0.0115f,
            ry = 0.0285f,
            rz = 0.0175f,
            stacks = 14,
            slices = 18,
            tiltZ = side * -0.18f,
        )
        // Outer helix contour
        addEllipsoid(
            builder,
            cx = side * 0.089f,
            cy = 0.118f,
            cz = -0.011f,
            rx = 0.0062f,
            ry = 0.021f,
            rz = 0.011f,
            stacks = 10,
            slices = 14,
            tiltZ = side * -0.22f,
        )
        return builder.build(
            materialType = MaterialType.SKIN_SOLID,
            baseColor = floatArrayOf(0.73f, 0.54f, 0.42f),
            roughness = 0.56f,
        )
    }

    private fun buildHairCapMesh(): GpuMesh {
        val builder = MeshBuilder()
        val stacks = 22
        val slices = 40
        val grid = Array(stacks + 1) { ShortArray(slices + 1) }

        val rx = 0.0895f
        val ry = 0.1195f
        val rz = 0.1055f
        val centerY = 0.120f
        val centerZ = -0.004f

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * (PI.toFloat() * 0.66f) // Covers crown, back, and sides above ears
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)

            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = (u * 2f - 1f) * PI.toFloat()
                val sinTheta = sin(theta)
                val cosTheta = cos(theta)

                // Hairline sweeps cleanly up over the forehead and lower behind the ears
                val frontMask = cosTheta.coerceAtLeast(0f)
                val lowerBack = (-cosTheta).coerceAtLeast(0f)
                val phiAdj = phi * (1f - 0.34f * frontMask + 0.16f * lowerBack)
                val sP = sin(phiAdj)
                val cP = cos(phiAdj)

                // Subtle volume variation for natural hair silhouette
                val wave = 1f + 0.018f * sin(theta * 7f) * sP
                val x = sP * sinTheta * rx * wave
                val y = cP * ry * wave + centerY
                val z = sP * cosTheta * rz * wave + centerZ

                grid[i][j] = builder.addVertex(x, y, z, u, v)
            }
        }
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                builder.addQuad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
            }
        }

        // Sideburn / temple hair tufts
        for (side in floatArrayOf(-1f, 1f)) {
            addEllipsoid(
                builder,
                cx = side * 0.0785f,
                cy = 0.118f,
                cz = 0.016f,
                rx = 0.0085f,
                ry = 0.025f,
                rz = 0.014f,
                stacks = 8,
                slices = 10,
            )
        }

        return builder.build(
            materialType = MaterialType.HAIR,
            baseColor = floatArrayOf(0.11f, 0.09f, 0.08f),
            roughness = 0.78f,
        )
    }

    private fun buildEyebrowMesh(side: Float): GpuMesh {
        val builder = MeshBuilder()
        val segs = 10
        val ring = 6
        val grid = Array(segs + 1) { ShortArray(ring + 1) }

        for (i in 0..segs) {
            val t = i.toFloat() / segs // 0 inner -> 1 outer
            val x = side * (0.014f + t * 0.036f)
            val arch = sin(t * PI.toFloat() * 0.92f) * 0.0055f - t * 0.002f
            val y = 0.141f + arch
            val z = 0.090f - (x * x) * 2.5f
            val rY = (0.0036f * (1f - 0.45f * t)).coerceAtLeast(0.0014f)
            val rZ = 0.0032f
            for (j in 0..ring) {
                val a = (j.toFloat() / ring) * 2f * PI.toFloat()
                grid[i][j] = builder.addVertex(x, y + sin(a) * rY, z + cos(a) * rZ, t, j.toFloat() / ring)
            }
        }
        for (i in 0 until segs) {
            for (j in 0 until ring) {
                builder.addQuad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
            }
        }
        return builder.build(
            materialType = MaterialType.HAIR,
            baseColor = floatArrayOf(0.10f, 0.08f, 0.07f),
            roughness = 0.85f,
        )
    }

    private fun buildSubtleFacialHairMesh(): GpuMesh {
        val builder = MeshBuilder()
        // Subtle jawline/chin/mustache contour slightly offset from face skin
        val stacks = 14
        val slices = 24
        val grid = Array(stacks + 1) { ShortArray(slices + 1) }
        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = PI.toFloat() * (0.64f + v * 0.28f)
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = (u * 2f - 1f) * 0.95f
                val sP = sin(phi)
                val cP = cos(phi)
                val nx = sP * sin(theta)
                val ny = cP
                val nz = sP * cos(theta)
                val t = ((0.05f - ny) / 1.05f).coerceIn(0f, 1f)
                val x = nx * 0.085f * (1f - 0.26f * t.pow(1.45f))
                val y = ny * 0.1145f + 0.1135f
                val z = nz * 0.0985f + 0.004f
                grid[i][j] = builder.addVertex(x, y, z, u, v)
            }
        }
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                builder.addQuad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
            }
        }
        // Subtle mustache bar above upper lip
        addEllipsoid(builder, 0f, 0.064f, 0.0955f, 0.025f, 0.0052f, 0.006f, 8, 14)

        return builder.build(
            materialType = MaterialType.FACIAL_HAIR,
            baseColor = floatArrayOf(0.14f, 0.11f, 0.10f),
            roughness = 0.88f,
        )
    }

    private fun buildEyeballs(): List<GpuMesh> {
        val list = ArrayList<GpuMesh>()
        for (side in floatArrayOf(-1f, 1f)) {
            val ex = side * EYE_OFFSET_X
            // Sclera sphere
            val sclera = MeshBuilder()
            addEllipsoid(sclera, ex, EYE_CENTER_Y, EYE_CENTER_Z, EYEBALL_RADIUS, EYEBALL_RADIUS, EYEBALL_RADIUS, 16, 20)
            list.add(
                sclera.build(
                    materialType = MaterialType.EYE_SCLERA,
                    baseColor = floatArrayOf(0.95f, 0.96f, 0.97f),
                    roughness = 0.12f,
                )
            )
            // Iris disc flush on front of eyeball
            val iris = MeshBuilder()
            addDiscFacingZ(iris, ex, EYE_CENTER_Y, EYE_CENTER_Z + EYEBALL_RADIUS + 0.0005f, 0.0063f, 20)
            list.add(
                iris.build(
                    materialType = MaterialType.EYE_IRIS,
                    baseColor = floatArrayOf(0.18f, 0.12f, 0.08f), // Natural deep brown iris
                    roughness = 0.15f,
                )
            )
            // Pupil disc
            val pupil = MeshBuilder()
            addDiscFacingZ(pupil, ex, EYE_CENTER_Y, EYE_CENTER_Z + EYEBALL_RADIUS + 0.0009f, 0.0031f, 16)
            list.add(
                pupil.build(
                    materialType = MaterialType.EYE_PUPIL,
                    baseColor = floatArrayOf(0.03f, 0.03f, 0.04f),
                    roughness = 0.05f,
                )
            )
        }
        return list
    }

    /**
     * Eyelid shells centered at local (0,0,0) with localPivot set to each eyeball center.
     * Rotating both upper lids and both lower lids in lockstep creates a physically
     * convincing bilateral blink with zero eyeball clipping.
     */
    private fun buildEyelidPair(isUpper: Boolean): List<GpuMesh> {
        val list = ArrayList<GpuMesh>()
        for (side in floatArrayOf(-1f, 1f)) {
            val builder = MeshBuilder()
            val stacks = 10
            val slices = 18
            val grid = Array(stacks + 1) { ShortArray(slices + 1) }

            val phiStart = if (isUpper) 0.0f else (PI.toFloat() * 0.5f)
            val phiEnd = if (isUpper) (PI.toFloat() * 0.5f) else (PI.toFloat() * 0.96f)

            for (i in 0..stacks) {
                val v = i.toFloat() / stacks
                val phi = phiStart + v * (phiEnd - phiStart)
                val sinPhi = sin(phi)
                val cosPhi = cos(phi)
                for (j in 0..slices) {
                    val u = j.toFloat() / slices
                    // Cover front ~155° hemisphere snugly
                    val theta = (u * 2f - 1f) * (PI.toFloat() * 0.45f)
                    val x = sinPhi * sin(theta) * (EYELID_RADIUS * 1.07f)
                    val y = cosPhi * EYELID_RADIUS
                    val z = sinPhi * cos(theta) * EYELID_RADIUS
                    grid[i][j] = builder.addVertex(x, y, z, u, v)
                }
            }
            for (i in 0 until stacks) {
                for (j in 0 until slices) {
                    builder.addQuad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
                }
            }
            list.add(
                builder.build(
                    materialType = MaterialType.SKIN_SOLID,
                    baseColor = floatArrayOf(0.73f, 0.55f, 0.43f),
                    roughness = 0.54f,
                    localPivot = floatArrayOf(side * EYE_OFFSET_X, EYE_CENTER_Y, EYE_CENTER_Z),
                )
            )
        }
        return list
    }

    private fun buildBodyMeshes(): List<GpuMesh> {
        val list = ArrayList<GpuMesh>()

        // Neck (skin tone, rises smoothly into head base)
        val neck = MeshBuilder()
        addLoftedTube(
            neck,
            listOf(
                floatArrayOf(1.41f, -0.004f, 0.064f, 0.060f),
                floatArrayOf(1.45f, -0.004f, 0.056f, 0.054f),
                floatArrayOf(1.50f, -0.002f, 0.053f, 0.052f),
                floatArrayOf(1.55f, 0.000f, 0.055f, 0.054f),
            ),
            slices = 24,
            capTop = true,
            capBottom = false,
        )
        list.add(neck.build(MaterialType.SKIN_SOLID, floatArrayOf(0.74f, 0.56f, 0.44f), roughness = 0.55f))

        // Tailored dark studio turtleneck/crewneck torso (chest, shoulders, waist)
        val torso = MeshBuilder()
        addLoftedTube(
            torso,
            listOf(
                floatArrayOf(0.92f, 0.000f, 0.145f, 0.105f), // lower waist / hem
                floatArrayOf(1.04f, 0.002f, 0.138f, 0.098f), // mid waist
                floatArrayOf(1.18f, 0.005f, 0.168f, 0.114f), // ribcage
                floatArrayOf(1.31f, 0.006f, 0.196f, 0.120f), // chest / pecs
                floatArrayOf(1.39f, 0.000f, 0.214f, 0.104f), // shoulders
                floatArrayOf(1.435f, -0.003f, 0.110f, 0.076f), // collar / trapezius slope
                floatArrayOf(1.452f, -0.003f, 0.066f, 0.064f), // neckline collar
            ),
            slices = 32,
            capTop = true,
            capBottom = true,
        )
        list.add(torso.build(MaterialType.CLOTH_TOP, floatArrayOf(0.14f, 0.17f, 0.23f), roughness = 0.80f))

        // Left & Right Arms + Forearms + Hands
        for (side in floatArrayOf(-1f, 1f)) {
            val sleeve = MeshBuilder()
            addEllipsoid(sleeve, side * 0.206f, 1.372f, 0.0f, 0.056f, 0.056f, 0.058f, 12, 16) // deltoid cap
            addLoftedTube(
                sleeve,
                listOf(
                    floatArrayOf(1.36f, -0.002f, 0.049f, 0.050f, side * 0.206f),
                    floatArrayOf(1.17f, -0.004f, 0.042f, 0.043f, side * 0.228f), // elbow
                    floatArrayOf(0.95f, 0.012f, 0.034f, 0.035f, side * 0.242f), // wrist cuff
                ),
                slices = 18,
                capTop = true,
                capBottom = true,
            )
            list.add(sleeve.build(MaterialType.CLOTH_TOP, floatArrayOf(0.13f, 0.16f, 0.22f), roughness = 0.82f))

            val hand = MeshBuilder()
            addEllipsoid(hand, side * 0.244f, 0.895f, 0.018f, 0.025f, 0.052f, 0.033f, 10, 14, tiltZ = side * 0.06f)
            list.add(hand.build(MaterialType.SKIN_SOLID, floatArrayOf(0.75f, 0.57f, 0.45f), roughness = 0.55f))
        }

        // Hips & Trousers
        val hips = MeshBuilder()
        addLoftedTube(
            hips,
            listOf(
                floatArrayOf(0.83f, 0.0f, 0.155f, 0.106f),
                floatArrayOf(0.93f, 0.0f, 0.150f, 0.104f),
            ),
            slices = 28,
            capTop = true,
            capBottom = true,
        )
        list.add(hips.build(MaterialType.CLOTH_BOTTOM, floatArrayOf(0.09f, 0.11f, 0.16f), roughness = 0.84f))

        for (side in floatArrayOf(-1f, 1f)) {
            val leg = MeshBuilder()
            addLoftedTube(
                leg,
                listOf(
                    floatArrayOf(0.87f, 0.0f, 0.074f, 0.078f, side * 0.088f),
                    floatArrayOf(0.68f, 0.004f, 0.066f, 0.070f, side * 0.090f),
                    floatArrayOf(0.49f, 0.008f, 0.056f, 0.059f, side * 0.092f), // knee
                    floatArrayOf(0.29f, -0.002f, 0.051f, 0.054f, side * 0.093f), // calf
                    floatArrayOf(0.07f, -0.004f, 0.039f, 0.042f, side * 0.094f), // ankle
                ),
                slices = 20,
                capTop = true,
                capBottom = true,
            )
            list.add(leg.build(MaterialType.CLOTH_BOTTOM, floatArrayOf(0.09f, 0.11f, 0.16f), roughness = 0.85f))

            val shoe = MeshBuilder()
            addEllipsoid(shoe, side * 0.094f, 0.038f, 0.040f, 0.044f, 0.036f, 0.098f, 10, 16)
            list.add(shoe.build(MaterialType.SHOES, floatArrayOf(0.05f, 0.06f, 0.08f), roughness = 0.45f))
        }

        return list
    }

    private fun buildPedestalDisc(): GpuMesh {
        val builder = MeshBuilder()
        val slices = 48
        val r = 0.56f
        val center = builder.addVertex(0f, 0f, 0f, 0.5f, 0.5f)
        val ring = ShortArray(slices + 1)
        for (i in 0..slices) {
            val a = (i.toFloat() / slices) * 2f * PI.toFloat()
            ring[i] = builder.addVertex(cos(a) * r, 0f, sin(a) * r, cos(a) * 0.5f + 0.5f, sin(a) * 0.5f + 0.5f)
        }
        for (i in 0 until slices) {
            builder.addTriangle(center, ring[i + 1], ring[i])
        }
        return builder.build(
            materialType = MaterialType.PEDESTAL,
            baseColor = floatArrayOf(0.07f, 0.10f, 0.16f),
            roughness = 0.35f,
            normalOverride = { _, _, _, _, _, _ -> floatArrayOf(0f, 1f, 0f) },
        )
    }

    private fun buildDegreeRingLines(): FloatArray {
        val pts = ArrayList<Float>()
        val outerR = 0.575f
        val innerR = 0.525f
        val ringSegs = 72
        for (i in 0 until ringSegs) {
            val a1 = (i.toFloat() / ringSegs) * 2f * PI.toFloat()
            val a2 = ((i + 1).toFloat() / ringSegs) * 2f * PI.toFloat()
            pts.add(cos(a1) * outerR); pts.add(0.002f); pts.add(sin(a1) * outerR)
            pts.add(cos(a2) * outerR); pts.add(0.002f); pts.add(sin(a2) * outerR)
        }
        // Precision tick marks every 30 degrees (12 ticks around 360°)
        for (deg in 0 until 360 step 30) {
            val a = Math.toRadians(deg.toDouble()).toFloat()
            val rIn = if (deg % 90 == 0) innerR - 0.04f else innerR
            pts.add(cos(a) * rIn); pts.add(0.003f); pts.add(sin(a) * rIn)
            pts.add(cos(a) * outerR); pts.add(0.003f); pts.add(sin(a) * outerR)
        }
        return pts.toFloatArray()
    }

    // --- Geometry primitive helpers ---

    private fun addLoftedTube(
        builder: MeshBuilder,
        rings: List<FloatArray>, // [y, zCenter, rx, rz, optional xCenter]
        slices: Int,
        capTop: Boolean,
        capBottom: Boolean,
    ) {
        val grid = Array(rings.size) { ShortArray(slices + 1) }
        for (i in rings.indices) {
            val ring = rings[i]
            val y = ring[0]
            val zc = ring[1]
            val rx = ring[2]
            val rz = ring[3]
            val xc = if (ring.size > 4) ring[4] else 0f
            val v = i.toFloat() / max(1, rings.size - 1)
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val a = u * 2f * PI.toFloat()
                grid[i][j] = builder.addVertex(xc + sin(a) * rx, y, zc + cos(a) * rz, u, v)
            }
        }
        for (i in 0 until rings.size - 1) {
            for (j in 0 until slices) {
                builder.addQuad(grid[i][j], grid[i][j + 1], grid[i + 1][j + 1], grid[i + 1][j])
            }
        }
        if (capBottom) {
            val b = rings.first()
            val xc = if (b.size > 4) b[4] else 0f
            val cIdx = builder.addVertex(xc, b[0], b[1], 0.5f, 0f)
            for (j in 0 until slices) {
                builder.addTriangle(cIdx, grid[0][j + 1], grid[0][j])
            }
        }
        if (capTop) {
            val t = rings.last()
            val xc = if (t.size > 4) t[4] else 0f
            val cIdx = builder.addVertex(xc, t[0], t[1], 0.5f, 1f)
            val last = rings.size - 1
            for (j in 0 until slices) {
                builder.addTriangle(cIdx, grid[last][j], grid[last][j + 1])
            }
        }
    }

    private fun addEllipsoid(
        builder: MeshBuilder,
        cx: Float,
        cy: Float,
        cz: Float,
        rx: Float,
        ry: Float,
        rz: Float,
        stacks: Int,
        slices: Int,
        tiltZ: Float = 0f,
    ) {
        val grid = Array(stacks + 1) { ShortArray(slices + 1) }
        val cosT = cos(tiltZ)
        val sinT = sin(tiltZ)

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI.toFloat()
            val sP = sin(phi)
            val cP = cos(phi)
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * 2f * PI.toFloat()
                val lx = sP * sin(theta) * rx
                val ly = cP * ry
                val lz = sP * cos(theta) * rz

                val rotX = lx * cosT - ly * sinT
                val rotY = lx * sinT + ly * cosT
                grid[i][j] = builder.addVertex(cx + rotX, cy + rotY, cz + lz, u, v)
            }
        }
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                builder.addQuad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
            }
        }
    }

    private fun addDiscFacingZ(
        builder: MeshBuilder,
        cx: Float,
        cy: Float,
        cz: Float,
        radius: Float,
        slices: Int,
    ) {
        val center = builder.addVertex(cx, cy, cz, 0.5f, 0.5f)
        val ring = ShortArray(slices + 1)
        for (i in 0..slices) {
            val a = (i.toFloat() / slices) * 2f * PI.toFloat()
            ring[i] = builder.addVertex(
                cx + cos(a) * radius,
                cy + sin(a) * radius,
                cz,
                cos(a) * 0.5f + 0.5f,
                sin(a) * 0.5f + 0.5f,
            )
        }
        for (i in 0 until slices) {
            builder.addTriangle(center, ring[i], ring[i + 1])
        }
    }
}
