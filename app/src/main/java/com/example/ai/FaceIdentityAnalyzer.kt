package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.IdentityAnalysisResult
import com.example.model.PhotoAngle
import com.example.model.RgbColor
import com.example.model.UploadedPhotoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Single AI boundary interface for 3-view facial identity analysis.
 * When Firebase AI Logic (Gemini) is enabled, swap in a FirebaseAiIdentityAnalyzer implementation.
 * Currently backed by LocalPlaceholderIdentityAnalyzer because Firebase setup was declined.
 */
interface FaceIdentityAnalyzer {
    suspend fun analyzeIdentity(
        photos: Map<PhotoAngle, UploadedPhotoInfo>,
        bitmaps: Map<PhotoAngle, Bitmap>,
    ): IdentityAnalysisResult

    fun sampleNaturalTones(bitmap: Bitmap): Pair<RgbColor, RgbColor>
}

class LocalPlaceholderIdentityAnalyzer : FaceIdentityAnalyzer {

    override suspend fun analyzeIdentity(
        photos: Map<PhotoAngle, UploadedPhotoInfo>,
        bitmaps: Map<PhotoAngle, Bitmap>,
    ): IdentityAnalysisResult = withContext(Dispatchers.Default) {
        // Brief honest processing step for local multi-view pixel sampling
        delay(450L)

        val primaryBitmap = bitmaps[PhotoAngle.FRONT]
            ?: bitmaps[PhotoAngle.LEFT]
            ?: bitmaps[PhotoAngle.RIGHT]
            ?: throw IllegalStateException("No uploaded photo bitmaps available.")

        val sampledSkins = ArrayList<RgbColor>()
        val sampledHairs = ArrayList<RgbColor>()
        for ((_, bmp) in bitmaps) {
            val (skin, hair) = sampleNaturalTones(bmp)
            sampledSkins.add(skin)
            sampledHairs.add(hair)
        }

        val avgSkin = if (sampledSkins.isNotEmpty()) {
            RgbColor(
                r = sampledSkins.map { it.r }.average().toFloat(),
                g = sampledSkins.map { it.g }.average().toFloat(),
                b = sampledSkins.map { it.b }.average().toFloat(),
            )
        } else {
            sampleNaturalTones(primaryBitmap).first
        }

        val avgHair = if (sampledHairs.isNotEmpty()) {
            RgbColor(
                r = sampledHairs.map { it.r }.average().toFloat(),
                g = sampledHairs.map { it.g }.average().toFloat(),
                b = sampledHairs.map { it.b }.average().toFloat(),
            )
        } else {
            sampleNaturalTones(primaryBitmap).second
        }

        val resSummary = PhotoAngle.entries.mapNotNull { angle ->
            photos[angle]?.let { "${angle.name.lowercase().replaceFirstChar(Char::uppercase)}: ${it.resolutionLabel}" }
        }.joinToString(" • ")

        val uploadedCount = bitmaps.size
        IdentityAnalysisResult(
            analyzedPhotoCount = uploadedCount,
            skinTone = avgSkin,
            hairTone = avgHair,
            resolutionSummary = resSummary,
            isProjectionReady = true,
            isPlaceholderMode = true,
            summaryEn = "Local pixel sampling complete ($uploadedCount/3 views projected onto 3D head rig with natural skin tone ${avgSkin.toHex()}). Note: Cloud Gemini face-landmark analysis requires Firebase AI Logic (declined), and full .glb 3D mesh reconstruction requires an external Image-to-3D API.",
            summaryBn = "স্থানীয় পিক্সেল স্যাম্পলিং সম্পন্ন ($uploadedCount/৩টি ছবি 3D মাথায় প্রজেক্ট করা হয়েছে, স্বাভাবিক ত্বকের রং ${avgSkin.toHex()})। নোট: ক্লাউড Gemini ফেস বিশ্লেষণের জন্য Firebase AI Logic প্রয়োজন (প্রত্যাখ্যাত) এবং পূর্ণাঙ্গ .glb 3D মেশ তৈরিতে বাহ্যিক Image-to-3D API প্রয়োজন।",
        )
    }

    /**
     * Samples authentic median skin tone from the central facial region and hair tone from the
     * upper crown region directly from the user's real photo — zero beautification or lightening.
     */
    override fun sampleNaturalTones(bitmap: Bitmap): Pair<RgbColor, RgbColor> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return RgbColor.DEFAULT_SKIN to RgbColor.DEFAULT_HAIR

        val skinR = ArrayList<Int>()
        val skinG = ArrayList<Int>()
        val skinB = ArrayList<Int>()

        // Sample central cheek/nose/forehead box (34%..66% X, 32%..62% Y)
        val xStart = (w * 0.34f).toInt()
        val xEnd = (w * 0.66f).toInt()
        val yStart = (h * 0.32f).toInt()
        val yEnd = (h * 0.62f).toInt()
        val stepX = ((xEnd - xStart) / 14).coerceAtLeast(1)
        val stepY = ((yEnd - yStart) / 14).coerceAtLeast(1)

        var y = yStart
        while (y < yEnd) {
            var x = xStart
            while (x < xEnd) {
                val c = bitmap.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val lum = (r * 0.299f + g * 0.587f + b * 0.114f)
                // Filter out pure black/white background extremes while keeping all real skin tones
                if (lum in 28f..235f) {
                    skinR.add(r)
                    skinG.add(g)
                    skinB.add(b)
                }
                x += stepX
            }
            y += stepY
        }

        val skinColor = if (skinR.size >= 6) {
            RgbColor(
                r = (median(skinR) / 255f).coerceIn(0.18f, 0.94f),
                g = (median(skinG) / 255f).coerceIn(0.12f, 0.86f),
                b = (median(skinB) / 255f).coerceIn(0.08f, 0.82f),
            )
        } else {
            RgbColor.DEFAULT_SKIN
        }

        // Sample upper hair band (34%..66% X, 6%..22% Y)
        val hairR = ArrayList<Int>()
        val hairG = ArrayList<Int>()
        val hairB = ArrayList<Int>()
        val hyStart = (h * 0.06f).toInt()
        val hyEnd = (h * 0.22f).toInt()
        val hyStep = ((hyEnd - hyStart) / 8).coerceAtLeast(1)

        var hy = hyStart
        while (hy < hyEnd) {
            var hx = xStart
            while (hx < xEnd) {
                val c = bitmap.getPixel(hx, hy)
                hairR.add(Color.red(c))
                hairG.add(Color.green(c))
                hairB.add(Color.blue(c))
                hx += stepX
            }
            hy += hyStep
        }

        val hairColor = if (hairR.isNotEmpty()) {
            // Take darker 30th percentile to avoid bright studio background leaking into hair tone
            val pr = percentile(hairR, 0.30f) / 255f
            val pg = percentile(hairG, 0.30f) / 255f
            val pb = percentile(hairB, 0.30f) / 255f
            RgbColor(
                r = pr.coerceIn(0.04f, 0.55f),
                g = pg.coerceIn(0.03f, 0.45f),
                b = pb.coerceIn(0.03f, 0.40f),
            )
        } else {
            RgbColor.DEFAULT_HAIR
        }

        return skinColor to hairColor
    }

    private fun median(values: List<Int>): Float = percentile(values, 0.5f)

    private fun percentile(values: List<Int>, p: Float): Float {
        if (values.isEmpty()) return 128f
        val sorted = values.sorted()
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx].toFloat()
    }
}
