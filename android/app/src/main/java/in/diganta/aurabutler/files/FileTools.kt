package `in`.diganta.aurabutler.files

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** The four tools on the File tools screen. */
enum class FileToolKind(val label: String, val actionLabel: String) {
    COMPRESS("Compress image", "Compress"),
    RESIZE("Resize image", "Resize"),
    PDF_TO_IMAGES("PDF to JPG/PNG", "Convert PDF"),
    IMAGES_TO_PDF("Images to PDF", "Make PDF")
}

/**
 * Runs the file tools on the phone with Android's own image and PDF APIs. Nothing is
 * uploaded. Outputs go to Downloads/AURA on Android 10 and later, and to the app's
 * Downloads folder on older versions.
 */
object FileTools {
    private const val OUTPUT_FOLDER = "AURA"
    private const val MAX_SIDE_PX = 4000
    private const val PDF_IMAGE_MAX_SIDE = 2480
    private const val PDF_RENDER_SCALE = 2f
    private const val PDF_MAX_PAGES = 60
    private const val MAX_SHRINK_STEPS = 6
    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val PAGE_MARGIN_PT = 24f

    sealed class Request {
        data class Compress(val uris: List<Uri>, val targetBytes: Long) : Request()
        data class Resize(val uris: List<Uri>, val percent: Int) : Request()
        data class PdfToImages(val uris: List<Uri>, val png: Boolean) : Request()
        data class ImagesToPdf(val uris: List<Uri>, val fitA4: Boolean) : Request()
    }

    data class Output(val name: String, val sizeBytes: Long, val location: String)

    data class Report(val outputs: List<Output>, val problems: List<String>)

    fun run(context: Context, request: Request): Report {
        val outputs = mutableListOf<Output>()
        val problems = mutableListOf<String>()
        when (request) {
            is Request.Compress -> {
                if (!FileMath.isValidTarget(request.targetBytes)) {
                    return Report(emptyList(), listOf("Target size must be between 10 KB and 50 MB."))
                }
                request.uris.forEach { uri ->
                    attempt(problems, labelOf(uri)) { outputs += compressOne(context, uri, request.targetBytes) }
                }
            }
            is Request.Resize -> {
                if (request.percent !in 10..100) {
                    return Report(emptyList(), listOf("Size must be between 10 and 100 percent."))
                }
                request.uris.forEach { uri ->
                    attempt(problems, labelOf(uri)) { outputs += resizeOne(context, uri, request.percent) }
                }
            }
            is Request.PdfToImages -> request.uris.forEach { uri ->
                attempt(problems, labelOf(uri)) { outputs += pdfToImages(context, uri, request.png, problems) }
            }
            is Request.ImagesToPdf -> {
                if (request.uris.isNotEmpty()) {
                    attempt(problems, "The selected images") {
                        outputs += imagesToPdf(context, request.uris, request.fitA4)
                    }
                }
            }
        }
        return Report(outputs, problems)
    }

    private inline fun attempt(problems: MutableList<String>, label: String, block: () -> Unit) {
        try {
            block()
        } catch (e: OutOfMemoryError) {
            problems += "$label is too large to process on this phone. Try a smaller file."
        } catch (e: Exception) {
            problems += "$label: ${e.message ?: "could not be processed"}"
        }
    }

    private fun labelOf(uri: Uri): String = uri.lastPathSegment ?: "This file"

    private fun compressOne(context: Context, uri: Uri, targetBytes: Long): Output {
        val source = flattenOnWhite(decodeOriented(context, uri, MAX_SIDE_PX))
        val bytes = fitIntoTarget(source, targetBytes)
            ?: throw IOException("could not reach that size. Try a larger target.")
        val name = "${baseName(context, uri)}_compressed_${FileMath.fileSuffix(targetBytes)}.jpg"
        return save(context, name, "image/jpeg") { out -> out.write(bytes) }
    }

    /** Finds the highest JPEG quality that fits. If nothing fits, shrinks the image and tries again. */
    private fun fitIntoTarget(start: Bitmap, targetBytes: Long): ByteArray? {
        var current = start
        repeat(MAX_SHRINK_STEPS) {
            val fitted = encodeWithinTarget(current, targetBytes)
            if (fitted != null) return fitted
            current = Bitmap.createScaledBitmap(current, shrink(current.width), shrink(current.height), true)
        }
        return null
    }

    private fun encodeWithinTarget(bitmap: Bitmap, targetBytes: Long): ByteArray? {
        var low = 5
        var high = 95
        var best: ByteArray? = null
        while (low <= high) {
            val middle = (low + high) / 2
            val candidate = encodeJpeg(bitmap, middle)
            if (candidate.size <= targetBytes) {
                best = candidate
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return best
    }

    private fun encodeJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun shrink(side: Int): Int = (side * 0.8f).toInt().coerceAtLeast(1)

    private fun resizeOne(context: Context, uri: Uri, percent: Int): Output {
        val source = flattenOnWhite(decodeOriented(context, uri, MAX_SIDE_PX))
        val width = (source.width * percent / 100).coerceAtLeast(1)
        val height = (source.height * percent / 100).coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        val name = "${baseName(context, uri)}_${percent}pct.jpg"
        return save(context, name, "image/jpeg") { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
    }

    private fun pdfToImages(
        context: Context,
        uri: Uri,
        png: Boolean,
        problems: MutableList<String>
    ): List<Output> {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("could not open this PDF")
        val base = baseName(context, uri)
        val results = mutableListOf<Output>()
        descriptor.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val total = renderer.pageCount
                if (total == 0) throw IOException("this PDF has no pages")
                val pageCount = minOf(total, PDF_MAX_PAGES)
                if (total > pageCount) {
                    problems += "Only the first $pageCount of $total pages were converted."
                }
                for (index in 0 until pageCount) {
                    renderer.openPage(index).use { page ->
                        val bitmap = renderPage(page)
                        val name = "${base}_page${index + 1}." + if (png) "png" else "jpg"
                        val output = if (png) {
                            save(context, name, "image/png") { out ->
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                            }
                        } else {
                            save(context, name, "image/jpeg") { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                            }
                        }
                        results += output
                        bitmap.recycle()
                    }
                }
            }
        }
        return results
    }

    private fun renderPage(page: PdfRenderer.Page): Bitmap {
        var scale = PDF_RENDER_SCALE
        val longest = maxOf(page.width, page.height)
        if (longest * scale > MAX_SIDE_PX) {
            scale = MAX_SIDE_PX.toFloat() / longest
        }
        val width = (page.width * scale).toInt().coerceAtLeast(1)
        val height = (page.height * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    private fun imagesToPdf(context: Context, uris: List<Uri>, fitA4: Boolean): Output {
        val document = PdfDocument()
        try {
            uris.forEachIndexed { index, uri ->
                val bitmap = decodeOriented(context, uri, PDF_IMAGE_MAX_SIDE)
                val pageWidth = if (fitA4) A4_WIDTH_PT else bitmap.width
                val pageHeight = if (fitA4) A4_HEIGHT_PT else bitmap.height
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                val page = document.startPage(info)
                drawOnPage(page.canvas, bitmap, pageWidth, pageHeight, fitA4)
                document.finishPage(page)
                bitmap.recycle()
            }
            val name = "${baseName(context, uris.first())}_${uris.size}pages.pdf"
            return save(context, name, "application/pdf") { out -> document.writeTo(out) }
        } finally {
            document.close()
        }
    }

    private fun drawOnPage(canvas: Canvas, bitmap: Bitmap, pageWidth: Int, pageHeight: Int, fitA4: Boolean) {
        canvas.drawColor(Color.WHITE)
        if (!fitA4) {
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            return
        }
        val scale = minOf(
            (pageWidth - 2 * PAGE_MARGIN_PT) / bitmap.width,
            (pageHeight - 2 * PAGE_MARGIN_PT) / bitmap.height
        )
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val left = (pageWidth - drawWidth) / 2f
        val top = (pageHeight - drawHeight) / 2f
        canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawWidth, top + drawHeight), null)
    }

    /** Decodes with downsampling and applies the EXIF rotation, so photos are not turned sideways. */
    private fun decodeOriented(context: Context, uri: Uri, maxSide: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("could not open this file")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("this is not an image")
        }
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxSide) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("could not decode this image")
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        return rotate(decoded, orientation)
    }

    private fun rotate(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** JPEG has no transparency, so transparent pixels become white. */
    private fun flattenOnWhite(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, 0f, 0f, null)
        return out
    }

    private fun baseName(context: Context, uri: Uri): String {
        val displayName = context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        return (displayName ?: uri.lastPathSegment ?: "file")
            .substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_-]+"), "_")
            .take(40)
            .ifBlank { "file" }
    }

    private fun save(context: Context, name: String, mime: String, writer: (OutputStream) -> Unit): Output =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(context, name, mime, writer)
        } else {
            saveToAppFolder(context, name, writer)
        }

    @SuppressLint("NewApi")
    private fun saveWithMediaStore(
        context: Context,
        name: String,
        mime: String,
        writer: (OutputStream) -> Unit
    ): Output {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$OUTPUT_FOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("could not create $name in Downloads")
        val stream = resolver.openOutputStream(uri) ?: run {
            resolver.delete(uri, null, null)
            throw IOException("could not write $name")
        }
        val counter = CountingOutput(stream)
        try {
            stream.use { writer(counter) }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        return Output(name, counter.count, "Downloads/$OUTPUT_FOLDER")
    }

    private fun saveToAppFolder(context: Context, name: String, writer: (OutputStream) -> Unit): Output {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IOException("no storage is available")
        val dir = File(base, OUTPUT_FOLDER).apply { mkdirs() }
        val file = File(dir, name)
        file.outputStream().use { writer(it) }
        return Output(name, file.length(), file.absolutePath)
    }

    private class CountingOutput(private val out: OutputStream) : OutputStream() {
        var count: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count += 1
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            count += len
        }

        override fun flush() {
            out.flush()
        }

        override fun close() {
            out.close()
        }
    }
}
