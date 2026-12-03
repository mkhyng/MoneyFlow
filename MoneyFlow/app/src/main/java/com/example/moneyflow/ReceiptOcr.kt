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
    val languages = listOf("rus", "eng", "tgk")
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
    try {
        val tess = TessBaseAPI()
        try {
            check(tess.init(folder.absolutePath, languages.joinToString("+")))
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            tess.setImage(image)
            return tess.utF8Text.orEmpty()
        } finally {
            tess.recycle()
        }
    } finally {
        image.recycle()
    }
}

private object ReceiptModelsLock
