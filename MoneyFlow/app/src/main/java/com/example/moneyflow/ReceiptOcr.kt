package com.example.moneyflow

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

internal fun readReceiptText(context: Context, uri: Uri): String {
    val folder = File(context.filesDir, "receipt-ocr-v1")
    val models = File(folder, "tessdata")
    check(models.isDirectory || models.mkdirs())
    val languages = listOf("tgk", "rus", "eng")
    synchronized(ReceiptModelsLock) {
        for (language in languages) {
            val name = "$language.traineddata"
            val model = File(models, name)
            if (model.isFile) continue
            val pending = File(models, "$name.tmp")
            context.assets.open("tessdata/$name").use { input ->
                pending.outputStream().use { output -> input.copyTo(output) }
            }
            check(pending.renameTo(model))
        }
    }
    val image = if (android.os.Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > 3000) decoder.setTargetSize(
                (info.size.width.toLong() * 3000 / largest).toInt().coerceAtLeast(1),
                (info.size.height.toLong() * 3000 / largest).toInt().coerceAtLeast(1)
            )
        }
    } else {
        val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { android.graphics.BitmapFactory.decodeStream(it, null, size) }
        val options = android.graphics.BitmapFactory.Options().apply {
            while (maxOf(size.outWidth, size.outHeight) / inSampleSize.coerceAtLeast(1) > 4000) {
                inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            }
        }
        requireNotNull(context.contentResolver.openInputStream(uri).use {
            android.graphics.BitmapFactory.decodeStream(it, null, options)
        })
    }
    val paper = cropReceiptWidth(image)
    try {
        val tess = TessBaseAPI()
        try {
            check(tess.init(folder.absolutePath, languages.joinToString("+")))
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            tess.setImage(paper)
            return tess.getUTF8Text().orEmpty()
        } finally {
            tess.recycle()
        }
    } finally {
        if (paper !== image) paper.recycle()
        image.recycle()
    }
}

private object ReceiptModelsLock

// Detect the paper across the middle of the image to exclude the table on either side.
private fun cropReceiptWidth(image: android.graphics.Bitmap): android.graphics.Bitmap {
    val preview = android.graphics.Bitmap.createScaledBitmap(image, 100, 100, true)
    val bright = try {
        BooleanArray(100) { x ->
            (30..74).count { y ->
                val color = preview.getPixel(x, y)
                val r = (color shr 16) and 255
                val g = (color shr 8) and 255
                val b = color and 255
                val low = minOf(r, g, b)
                low >= 148 && maxOf(r, g, b) - low <= 34
            } >= 29
        }
    } finally {
        if (preview !== image) preview.recycle()
    }
    val center = (35..65).firstOrNull { bright[it] && (it-4..it+4).all { x -> bright[x] } } ?: return image
    val start = (center downTo 0).firstOrNull { !bright[it] }?.let { (it + 1).coerceAtLeast(0) } ?: 0
    val end = (center..99).firstOrNull { !bright[it] }?.let { (it + 1).coerceAtMost(100) } ?: 100
    if (end - start !in 30..94) return image
    val x = image.width * start / 100
    return android.graphics.Bitmap.createBitmap(image, x, 0, image.width * end / 100 - x, image.height)
}
