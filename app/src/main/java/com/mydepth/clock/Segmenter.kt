package com.mydepth.clock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlin.math.max
import kotlin.math.min

object ImageUtil {
    /** Loads a photo, upright, at most [maxSide] px on the long side, as an ARGB_8888 software bitmap. */
    fun decode(ctx: Context, uri: Uri, maxSide: Int): Bitmap {
        val bmp: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(ctx.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val sz = info.size
                val scale = min(1f, maxSide.toFloat() / max(sz.width, sz.height))
                if (scale < 1f) decoder.setTargetSize((sz.width * scale).toInt(), (sz.height * scale).toInt())
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
                ?: throw IllegalStateException("Cannot decode image")
        }
        return if (bmp.config != Bitmap.Config.ARGB_8888 || !bmp.isMutable) {
            bmp.copy(Bitmap.Config.ARGB_8888, true)
        } else bmp
    }
}

/**
 * Cuts the main subject out of a photo with Google's free on-device AI (ML Kit).
 * 1st try: Subject Segmentation (people, pets, objects).
 * Fallback: Selfie Segmentation (people only, built into the app).
 * The callback always runs on the main thread. fg == null means no subject was found.
 */
object Segmenter {
    private val main = Handler(Looper.getMainLooper())

    fun extract(input: Bitmap, callback: (fg: Bitmap?, error: String?) -> Unit) {
        val image = InputImage.fromBitmap(input, 0)
        val subject = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        )
        subject.process(image)
            .addOnSuccessListener { result ->
                val fg = result.foregroundBitmap
                if (fg != null && hasContent(fg)) {
                    val out = if (fg.width != input.width || fg.height != input.height) {
                        Bitmap.createScaledBitmap(fg, input.width, input.height, true)
                    } else fg
                    main.post { callback(out, null) }
                } else {
                    selfie(input, image, null, callback)
                }
                subject.close()
            }
            .addOnFailureListener { e ->
                subject.close()
                selfie(input, image, e.message, callback)
            }
    }

    private fun selfie(input: Bitmap, image: InputImage, firstError: String?, callback: (Bitmap?, String?) -> Unit) {
        val seg = Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
        )
        seg.process(image)
            .addOnSuccessListener { mask ->
                Thread {
                    val fg = try { applyMask(input, mask) } catch (e: Throwable) { null }
                    main.post {
                        if (fg != null) callback(fg, null)
                        else callback(null, explain(firstError))
                    }
                }.start()
                seg.close()
            }
            .addOnFailureListener {
                seg.close()
                main.post { callback(null, explain(firstError)) }
            }
    }

    private fun explain(err: String?): String =
        if (err != null && err.contains("download", ignoreCase = true))
            "The AI cut-out model is still downloading (needs internet once). Try again in a minute."
        else
            "Couldn't find a clear subject in this photo. Try a photo with a person, pet or object in front."

    private fun applyMask(input: Bitmap, mask: SegmentationMask): Bitmap? {
        val mw = mask.width
        val mh = mask.height
        val src = if (input.width != mw || input.height != mh) Bitmap.createScaledBitmap(input, mw, mh, true) else input
        val px = IntArray(mw * mh)
        src.getPixels(px, 0, mw, 0, 0, mw, mh)
        val buf = mask.buffer
        buf.rewind()
        var kept = 0
        for (i in 0 until mw * mh) {
            val conf = buf.float
            val a = ((conf - 0.35f) / 0.3f).coerceIn(0f, 1f)
            val alpha = (a * 255).toInt()
            if (alpha > 128) kept++
            px[i] = (alpha shl 24) or (px[i] and 0x00FFFFFF)
        }
        if (kept < mw * mh / 100) return null
        val out = Bitmap.createBitmap(px, mw, mh, Bitmap.Config.ARGB_8888)
        return if (out.width != input.width || out.height != input.height) {
            Bitmap.createScaledBitmap(out, input.width, input.height, true)
        } else out
    }

    private fun hasContent(b: Bitmap): Boolean {
        val small = Bitmap.createScaledBitmap(b, 32, 32, false)
        var n = 0
        for (y in 0 until 32) for (x in 0 until 32) if ((small.getPixel(x, y) ushr 24) > 128) n++
        return n >= 8
    }
}
