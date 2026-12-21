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
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicLong

/** The four tools on the File tools screen. */
enum class FileToolKind(val label: String, val actionLabel: String) {
    COMPRESS("Compress image", "Compress"),
    RESIZE("Resize image", "Resize"),
    PDF_TO_IMAGES("PDF to JPG/PNG", "Convert PDF"),
    IMAGES_TO_PDF("Images to PDF", "Make PDF")
}

/**
 * Runs the file tools on the phone with Android's own image and PDF APIs. Nothing is
 * uploaded. Outputs go to Downloads/Butler on Android 10 and later, and to the app's
 * Downloads folder on older versions.
 */
object FileTools {
    private const val OUTPUT_FOLDER = "Butler"
    private const val MAX_SIDE_PX = 3072
    private const val PDF_IMAGE_MAX_SIDE = 2480
    private const val PDF_RENDER_SCALE = 2f
    private const val PDF_MAX_PAGES = 60
    private const val MAX_PDF_SOURCE_BYTES = 100L * 1024L * 1024L
    private const val MAX_IMAGE_SOURCE_BYTES = 200L * 1024L * 1024L
    private const val MAX_SHRINK_STEPS = 24
    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842
    private const val PAGE_MARGIN_PT = 24f
    private val outputSequence = AtomicLong(0L)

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
                    attempt(problems, labelOf(context, uri)) { outputs += compressOne(context, uri, request.targetBytes) }
                }
            }
            is Request.Resize -> {
                if (request.percent !in 10..100) {
                    return Report(emptyList(), listOf("Size must be between 10 and 100 percent."))
                }
                request.uris.forEach { uri ->
                    attempt(problems, labelOf(context, uri)) { outputs += resizeOne(context, uri, request.percent) }
                }
            }
            is Request.PdfToImages -> request.uris.forEach { uri ->
                attempt(problems, labelOf(context, uri)) { outputs += pdfToImages(context, uri, request.png, problems) }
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

    private fun labelOf(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf(String::isNotBlank) else null
            }
        }.getOrNull()
            ?: uri.lastPathSegment
                ?.takeIf { segment -> segment.isNotBlank() && !segment.all(Char::isDigit) }
            ?: "Selected file"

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
        try {
            repeat(MAX_SHRINK_STEPS) {
                val fitted = encodeWithinTarget(current, targetBytes)
                if (fitted != null) return fitted
                val nextWidth = shrink(current.width)
                val nextHeight = shrink(current.height)
                if (nextWidth == current.width && nextHeight == current.height) return null
                val smaller = Bitmap.createScaledBitmap(current, nextWidth, nextHeight, true)
                if (smaller !== current && !current.isRecycled) current.recycle()
                current = smaller
            }
            return null
        } finally {
            if (!current.isRecycled) current.recycle()
        }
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
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
            throw IOException("Android could not encode the compressed image.")
        }
        return out.toByteArray()
    }

    private fun shrink(side: Int): Int = (side * 0.8f).toInt().coerceAtLeast(1)

    private fun resizeOne(context: Context, uri: Uri, percent: Int): Output {
        val source = flattenOnWhite(decodeOriented(context, uri, MAX_SIDE_PX))
        val width = (source.width * percent / 100).coerceAtLeast(1)
        val height = (source.height * percent / 100).coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        val name = "${baseName(context, uri)}_${percent}pct.jpg"
        return try {
            save(context, name, "image/jpeg") { out ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                    throw IOException("Android could not encode the resized image.")
                }
            }
        } finally {
            if (scaled !== source && !scaled.isRecycled) scaled.recycle()
            if (!source.isRecycled) source.recycle()
        }
    }

    private fun pdfToImages(
        context: Context,
        uri: Uri,
        png: Boolean,
        problems: MutableList<String>
    ): List<Output> {
        // PdfRenderer requires a seekable file descriptor. Many cloud/document providers
        // return pipes or non-seekable descriptors, so stage a bounded local copy first.
        val temporaryPdf = File.createTempFile("aura_pdf_", ".pdf", context.cacheDir)
        try {
            val input = openUriStream(context, uri)
            input.use { source ->
                temporaryPdf.outputStream().buffered().use { destination ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_PDF_SOURCE_BYTES) {
                            throw IOException("PDF is larger than the 100 MB on-device conversion limit.")
                        }
                        destination.write(buffer, 0, count)
                    }
                }
            }
            if (temporaryPdf.length() < 5L) {
                throw IOException("this PDF is empty or incomplete")
            }
            val header = ByteArray(5)
            temporaryPdf.inputStream().use { inputStream ->
                if (inputStream.read(header) != header.size ||
                    String(header, Charsets.US_ASCII) != "%PDF-"
                ) {
                    throw IOException("the selected file is not a valid PDF")
                }
            }

            val base = baseName(context, uri)
            val results = mutableListOf<Output>()
            ParcelFileDescriptor.open(
                temporaryPdf,
                ParcelFileDescriptor.MODE_READ_ONLY
            ).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val total = renderer.pageCount
                    if (total == 0) throw IOException("this PDF has no pages")
                    val pageCount = minOf(total, PDF_MAX_PAGES)
                    if (total > pageCount) {
                        problems += "Only the first $pageCount of $total pages were converted."
                    }
                    for (index in 0 until pageCount) {
                        renderer.openPage(index).use { page ->
                            val bitmap = renderPage(page)
                            try {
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
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
            return results
        } finally {
            temporaryPdf.delete()
        }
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
        if (uris.isEmpty()) throw IOException("Select at least one image.")
        if (uris.size > PDF_MAX_PAGES) {
            throw IOException("Select up to $PDF_MAX_PAGES images for one PDF.")
        }
        val document = PdfDocument()
        try {
            uris.forEachIndexed { index, uri ->
                val bitmap = decodeOriented(context, uri, PDF_IMAGE_MAX_SIDE)
                try {
                    val pageWidth = if (fitA4) A4_WIDTH_PT else bitmap.width
                    val pageHeight = if (fitA4) A4_HEIGHT_PT else bitmap.height
                    val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                    val page = document.startPage(info)
                    try {
                        drawOnPage(page.canvas, bitmap, pageWidth, pageHeight, fitA4)
                    } finally {
                        document.finishPage(page)
                    }
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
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

    /**
     * Copies one selected image to a bounded cache file before decoding it.
     * Android photo/document providers can return one-shot pipes or null from
     * openInputStream; staging once also makes the bounds/decode/EXIF passes reliable.
     */
    private fun decodeOriented(context: Context, uri: Uri, maxSide: Int): Bitmap {
        val sourceFile = copyUriToCache(
            context = context,
            uri = uri,
            prefix = "aura_image_",
            suffix = ".source",
            maxBytes = MAX_IMAGE_SOURCE_BYTES,
            tooLargeMessage = "Image is larger than the 200 MB on-device processing limit."
        )
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            FileInputStream(sourceFile).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("The selected file is not a supported image.")
            }

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sample > maxSide) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = FileInputStream(sourceFile).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: throw IOException("Android could not decode this image. Try exporting it as JPG or PNG.")

            val orientation = FileInputStream(sourceFile).use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
            return rotate(decoded, orientation)
        } finally {
            sourceFile.delete()
        }
    }

    /**
     * Prefer ContentResolver.openInputStream, then fall back to a file descriptor.
     * The second path handles providers that expose a descriptor but no stream.
     */
    private fun openUriStream(context: Context, uri: Uri): InputStream {
        var firstFailure: Exception? = null
        try {
            context.contentResolver.openInputStream(uri)?.let { return it }
        } catch (error: Exception) {
            firstFailure = error
        }

        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.let { descriptor ->
                return ParcelFileDescriptor.AutoCloseInputStream(descriptor)
            }
        } catch (error: Exception) {
            if (firstFailure == null) firstFailure = error
        }

        throw IOException(
            "Android could not read the selected file. Choose it again from Files or Photos and allow AURA to access it.",
            firstFailure
        )
    }

    /** Stages a provider URI once so non-seekable/cloud picker streams can be read safely. */
    private fun copyUriToCache(
        context: Context,
        uri: Uri,
        prefix: String,
        suffix: String,
        maxBytes: Long,
        tooLargeMessage: String
    ): File {
        val staged = File.createTempFile(prefix, suffix, context.cacheDir)
        try {
            openUriStream(context, uri).use { source ->
                staged.outputStream().buffered().use { destination ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > maxBytes) throw IOException(tooLargeMessage)
                        destination.write(buffer, 0, count)
                    }
                }
            }
            if (staged.length() == 0L) throw IOException("The selected file is empty.")
            return staged
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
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
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return rotated
    }

    /** JPEG has no transparency, so transparent pixels become white. */
    private fun flattenOnWhite(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(source, 0f, 0f, null)
            return out
        } catch (error: Exception) {
            out.recycle()
            throw error
        } finally {
            if (!source.isRecycled) source.recycle()
        }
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

    private fun save(context: Context, name: String, mime: String, writer: (OutputStream) -> Unit): Output {
        val dot = name.lastIndexOf('.')
        val suffix = "_${System.currentTimeMillis()}_${outputSequence.incrementAndGet()}"
        val uniqueName = if (dot > 0) {
            name.substring(0, dot) + suffix + name.substring(dot)
        } else {
            name + suffix
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(context, uniqueName, mime, writer)
        } else {
            saveToAppFolder(context, uniqueName, writer)
        }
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
