package com.example.export

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.extensions.ExportFormat
import com.example.extensions.FloorPlanExporter
import com.example.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportedShareFile(
    val uri: Uri,
    val fileName: String,
    val mimeType: String
)

/**
 * Implements the FloorPlanExporter extension contract for PNG and Vector PDF export.
 */
class PlanSketchExporter(
    private val options: ExportOptions = ExportOptions()
) : FloorPlanExporter {
    override val supportedFormats: Set<ExportFormat> = setOf(ExportFormat.PNG, ExportFormat.PDF)

    override suspend fun export(
        project: Project,
        format: ExportFormat,
        output: OutputStream
    ): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            when (format) {
                ExportFormat.PNG -> FloorPlanExportRenderer.writePng(project, options, output)
                ExportFormat.PDF -> FloorPlanExportRenderer.writePdf(project, options, output)
                else -> error("Format $format is not enabled")
            }
        }
    }
}

/**
 * Handles scoped-storage saving to Gallery (Pictures/PlanSketch) and Downloads (Downloads/PlanSketch),
 * as well as secure FileProvider export for the Android Share Sheet.
 */
object ExportFileManager {

    private fun buildFileName(project: Project, options: ExportOptions): String {
        val base = (options.titleBlockProjectName.trim().ifEmpty { project.name })
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { "PlanSketch" }
            .take(48)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${base}_${stamp}.${options.format.extension}"
    }

    private fun renderToStream(project: Project, options: ExportOptions, output: OutputStream) {
        when (options.format) {
            ExportOutputFormat.PNG -> FloorPlanExportRenderer.writePng(project, options, output)
            ExportOutputFormat.PDF -> FloorPlanExportRenderer.writePdf(project, options, output)
        }
    }

    suspend fun exportToCacheForSharing(
        context: Context,
        project: Project,
        options: ExportOptions
    ): Result<ExportedShareFile> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Keep cache tidy by removing older temporary share files
            exportDir.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.drop(6)
                ?.forEach { it.delete() }

            val fileName = buildFileName(project, options)
            val file = File(exportDir, fileName)
            FileOutputStream(file).use { out ->
                renderToStream(project, options, out)
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            ExportedShareFile(
                uri = uri,
                fileName = fileName,
                mimeType = options.format.mimeType
            )
        }
    }

    fun launchShareSheet(context: Context, shareFile: ExportedShareFile) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = shareFile.mimeType
            putExtra(Intent.EXTRA_STREAM, shareFile.uri)
            putExtra(Intent.EXTRA_SUBJECT, shareFile.fileName)
            clipData = ClipData.newUri(context.contentResolver, shareFile.fileName, shareFile.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share ${shareFile.fileName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    suspend fun saveToGallery(
        context: Context,
        project: Project,
        options: ExportOptions
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pngOptions = options.copy(format = ExportOutputFormat.PNG)
            val fileName = buildFileName(project, pngOptions)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PlanSketch")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Gallery entry")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FloorPlanExportRenderer.writePng(project, pngOptions, out)
                    } ?: error("Could not open Gallery output stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "Saved to Gallery (Pictures/PlanSketch/$fileName)"
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                    "PlanSketch"
                ).apply { mkdirs() }
                val target = File(dir, fileName)
                FileOutputStream(target).use { out ->
                    FloorPlanExportRenderer.writePng(project, pngOptions, out)
                }
                MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/png"), null)
                "Saved to Pictures/PlanSketch/$fileName"
            }
        }
    }

    suspend fun saveToDownloads(
        context: Context,
        project: Project,
        options: ExportOptions
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = buildFileName(project, options)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, options.format.mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PlanSketch")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Downloads entry")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        renderToStream(project, options, out)
                    } ?: error("Could not open Downloads output stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "Saved to Downloads/PlanSketch/$fileName"
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "PlanSketch"
                ).apply { mkdirs() }
                val target = File(dir, fileName)
                FileOutputStream(target).use { out ->
                    renderToStream(project, options, out)
                }
                "Saved to Downloads/PlanSketch/$fileName"
            }
        }
    }

    private fun build3dScreenshotFileName(projectName: String): String {
        val base = projectName
            .trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { "PlanSketch" }
            .take(44)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${base}_3D_${stamp}.png"
    }

    suspend fun exportPngBytesForSharing(
        context: Context,
        projectName: String,
        pngBytes: ByteArray
    ): Result<ExportedShareFile> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            exportDir.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.drop(6)
                ?.forEach { it.delete() }

            val fileName = build3dScreenshotFileName(projectName)
            val file = File(exportDir, fileName)
            FileOutputStream(file).use { out -> out.write(pngBytes) }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            ExportedShareFile(uri = uri, fileName = fileName, mimeType = "image/png")
        }
    }

    suspend fun savePngBytesToGallery(
        context: Context,
        projectName: String,
        pngBytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = build3dScreenshotFileName(projectName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PlanSketch")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Gallery entry")
                try {
                    resolver.openOutputStream(uri)?.use { out -> out.write(pngBytes) }
                        ?: error("Could not open Gallery output stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "3D HD PNG saved to Gallery (Pictures/PlanSketch/$fileName)"
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                    "PlanSketch"
                ).apply { mkdirs() }
                val target = File(dir, fileName)
                FileOutputStream(target).use { out -> out.write(pngBytes) }
                MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/png"), null)
                "3D HD PNG saved to Pictures/PlanSketch/$fileName"
            }
        }
    }

    suspend fun savePngBytesToDownloads(
        context: Context,
        projectName: String,
        pngBytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = build3dScreenshotFileName(projectName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "image/png")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PlanSketch")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Downloads entry")
                try {
                    resolver.openOutputStream(uri)?.use { out -> out.write(pngBytes) }
                        ?: error("Could not open Downloads output stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "3D HD PNG saved to Downloads/PlanSketch/$fileName"
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "PlanSketch"
                ).apply { mkdirs() }
                val target = File(dir, fileName)
                FileOutputStream(target).use { out -> out.write(pngBytes) }
                "3D HD PNG saved to Downloads/PlanSketch/$fileName"
            }
        }
    }
}
