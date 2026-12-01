package `in`.diganta.aurabutler.maintenance

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves diagnostic reports in the visible Downloads/Butler/Reports folder. */
object DiagnosticReportWriter {
    fun save(context: Context, report: String): String {
        val name = "AURA_Diagnostics_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.txt"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Butler/Reports")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Android could not create Downloads/Butler/Reports.")
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.write(report)
                } ?: throw IllegalStateException("Android could not open the report output stream.")
                context.contentResolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null,
                    null
                )
            } catch (error: Exception) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw error
            }
            return "Downloads/Butler/Reports/$name"
        }

        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.filesDir
        val folder = File(root, "Butler/Reports")
        if (!folder.exists() && !folder.mkdirs()) {
            throw IllegalStateException("Could not create the app's Butler report folder.")
        }
        File(folder, name).writeText(report, Charsets.UTF_8)
        return "Android/data/${context.packageName}/files/Download/Butler/Reports/$name"
    }
}