package com.example.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.sqrt

/**
 * Interleaved vertex layout: [px, py, pz, nx, ny, nz, u, v] = 8 floats per vertex.
 */
class GpuMesh(
    val vertices: FloatArray,
    val indices: ShortArray,
    val materialType: MaterialType,
    val baseColor: FloatArray = floatArrayOf(0.8f, 0.8f, 0.8f),
    val roughness: Float = 0.5f,
    val localPivot: FloatArray = floatArrayOf(0f, 0f, 0f),
) {
    val vertexCount: Int = vertices.size / 8
    val indexCount: Int = indices.size

    val vertexBuffer: FloatBuffer =
        ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(vertices)
                position(0)
            }

    val indexBuffer: ShortBuffer =
        ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .apply {
                put(indices)
                position(0)
            }
}

enum class MaterialType(val shaderId: Int) {
    SKIN_HEAD(0),       // Supports Front/Left/Right photo texture blending
    SKIN_SOLID(1),      // Uses natural sampled skin RGB (nose/ears/eyelids/neck/hands)
    HAIR(2),            // Matte dark hair / eyebrows
    EYE_SCLERA(3),      // Glossy eyeball sclera with subtle wet glint
    EYE_IRIS(4),        // Crisp natural iris ring
    EYE_PUPIL(5),       // Deep glossy pupil + corneal glint
    LIPS(6),            // Natural muted lip tone (derived from skin, never neon)
    CLOTH_TOP(7),       // Tailored dark charcoal studio knit top
    CLOTH_BOTTOM(8),    // Deep slate studio trousers
    SHOES(9),           // Matte obsidian shoes
    PEDESTAL(10),       // Dark brushed metallic studio floor ring
    FACIAL_HAIR(11),    // Subtle natural stubble/beard tint
}

class MeshBuilder {
    private val positions = ArrayList<Float>()
    private val uvs = ArrayList<Float>()
    private val indices = ArrayList<Short>()

    fun addVertex(x: Float, y: Float, z: Float, u: Float, v: Float): Short {
        val idx = (positions.size / 3).toShort()
        positions.add(x)
        positions.add(y)
        positions.add(z)
        uvs.add(u)
        uvs.add(v)
        return idx
    }

    fun addTriangle(a: Short, b: Short, c: Short) {
        indices.add(a)
        indices.add(b)
        indices.add(c)
    }

    fun addQuad(a: Short, b: Short, c: Short, d: Short) {
        addTriangle(a, b, c)
        addTriangle(a, c, d)
    }

    fun build(
        materialType: MaterialType,
        baseColor: FloatArray = floatArrayOf(0.8f, 0.8f, 0.8f),
        roughness: Float = 0.5f,
        localPivot: FloatArray = floatArrayOf(0f, 0f, 0f),
        normalOverride: ((px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float) -> FloatArray)? = null,
    ): GpuMesh {
        val vCount = positions.size / 3
        val normals = FloatArray(vCount * 3)

        // Accumulate area-weighted face normals for smooth organic shading
        var i = 0
        while (i < indices.size) {
            val ia = indices[i].toInt() and 0xFFFF
            val ib = indices[i + 1].toInt() and 0xFFFF
            val ic = indices[i + 2].toInt() and 0xFFFF

            val ax = positions[ia * 3]
            val ay = positions[ia * 3 + 1]
            val az = positions[ia * 3 + 2]

            val ux = positions[ib * 3] - ax
            val uy = positions[ib * 3 + 1] - ay
            val uz = positions[ib * 3 + 2] - az

            val vx = positions[ic * 3] - ax
            val vy = positions[ic * 3 + 1] - ay
            val vz = positions[ic * 3 + 2] - az

            val fnx = uy * vz - uz * vy
            val fny = uz * vx - ux * vz
            val fnz = ux * vy - uy * vx

            normals[ia * 3] += fnx; normals[ia * 3 + 1] += fny; normals[ia * 3 + 2] += fnz
            normals[ib * 3] += fnx; normals[ib * 3 + 1] += fny; normals[ib * 3 + 2] += fnz
            normals[ic * 3] += fnx; normals[ic * 3 + 1] += fny; normals[ic * 3 + 2] += fnz
            i += 3
        }

        val interleaved = FloatArray(vCount * 8)
        for (v in 0 until vCount) {
            val px = positions[v * 3]
            val py = positions[v * 3 + 1]
            val pz = positions[v * 3 + 2]

            var nx = normals[v * 3]
            var ny = normals[v * 3 + 1]
            var nz = normals[v * 3 + 2]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                nx /= len; ny /= len; nz /= len
            } else {
                nx = 0f; ny = 1f; nz = 0f
            }

            if (normalOverride != null) {
                val n = normalOverride(px, py, pz, nx, ny, nz)
                nx = n[0]; ny = n[1]; nz = n[2]
            }

            val base = v * 8
            interleaved[base] = px
            interleaved[base + 1] = py
            interleaved[base + 2] = pz
            interleaved[base + 3] = nx
            interleaved[base + 4] = ny
            interleaved[base + 5] = nz
            interleaved[base + 6] = uvs[v * 2]
            interleaved[base + 7] = uvs[v * 2 + 1]
        }

        return GpuMesh(
            vertices = interleaved,
            indices = indices.toShortArray(),
            materialType = materialType,
            baseColor = baseColor,
            roughness = roughness,
            localPivot = localPivot,
        )
    }
}
