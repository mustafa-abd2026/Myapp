package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportUtils {
    private val BLOCKED_EXTENSIONS = setOf(
        "apk", "exe", "msi", "bat", "cmd", "sh", "com", "scr", "js", "jar", "dex", "so"
    )

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun sharePlainText(context: Context, title: String, content: String) {
        val combined = buildString {
            if (title.isNotBlank()) {
                append(title.trim())
                append("\n\n")
            }
            append(content)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "ملاحظة" })
            putExtra(Intent.EXTRA_TEXT, combined)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة الملاحظة"))
    }

    fun exportNoteToPdfAndShare(context: Context, title: String, content: String): Result<File> = try {
        val pdf = PdfDocument()
        val pageWidth = 595 // A4 points
        val pageHeight = 842
        val margin = 42
        val usableWidth = pageWidth - margin * 2

        val baseFont = loadArabicTypeface(context, bold = false)
        val boldFont = loadArabicTypeface(context, bold = true)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#171717")
            textSize = 20f
            typeface = boldFont
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2A2A")
            textSize = 13.5f
            typeface = baseFont
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#777777")
            textSize = 10f
            typeface = baseFont
            textAlign = Paint.Align.RIGHT
        }

        val fullText = content.ifBlank { " " }
        val bodyLayout = StaticLayout.Builder.obtain(fullText, 0, fullText.length, bodyPaint, usableWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(5f, 1.18f)
            .build()

        var startLine = 0
        var pageNum = 1
        while (startLine < bodyLayout.lineCount || pageNum == 1) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            var y = margin.toFloat()
            if (pageNum == 1) {
                val safeTitle = title.ifBlank { "بدون عنوان" }
                val titleLayout = StaticLayout.Builder.obtain(safeTitle, 0, safeTitle.length, titlePaint, usableWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.RTL)
                    .build()
                canvas.save()
                canvas.translate(margin.toFloat(), y)
                titleLayout.draw(canvas)
                canvas.restore()
                y += titleLayout.height + 10f

                val dateLabel = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date())
                canvas.drawText(dateLabel, (pageWidth - margin).toFloat(), y + 10f, metaPaint)
                y += 22f

                val linePaint = Paint().apply {
                    color = Color.parseColor("#EAEAEA")
                    strokeWidth = 1f
                }
                canvas.drawLine(margin.toFloat(), y, (pageWidth - margin).toFloat(), y, linePaint)
                y += 18f
            }

            val availableHeight = pageHeight - margin - y
            var endLine = startLine
            val startTop = if (startLine < bodyLayout.lineCount) bodyLayout.getLineTop(startLine) else 0
            while (endLine < bodyLayout.lineCount &&
                bodyLayout.getLineBottom(endLine) - startTop <= availableHeight
            ) {
                endLine++
            }
            if (endLine == startLine && startLine < bodyLayout.lineCount) {
                endLine = startLine + 1
            }

            canvas.save()
            canvas.clipRect(margin.toFloat(), y, (pageWidth - margin).toFloat(), pageHeight - margin.toFloat())
            canvas.translate(margin.toFloat(), y - startTop)
            bodyLayout.draw(canvas)
            canvas.restore()

            pdf.finishPage(page)
            startLine = endLine
            pageNum++
            if (startLine >= bodyLayout.lineCount) break
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "note_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()

        shareCachedFile(context, file, "application/pdf", "مشاركة ملف PDF")
        Result.success(file)
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun exportNoteToImageAndShare(context: Context, title: String, content: String): Result<File> = try {
        val width = 1080
        val padding = 72
        val usableWidth = width - padding * 2

        val baseFont = loadArabicTypeface(context, bold = false)
        val boldFont = loadArabicTypeface(context, bold = true)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#171717")
            textSize = 44f
            typeface = boldFont
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2A2A")
            textSize = 30f
            typeface = baseFont
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#777777")
            textSize = 22f
            typeface = baseFont
            textAlign = Paint.Align.RIGHT
        }

        val safeTitle = title.ifBlank { "بدون عنوان" }
        val safeContent = content.ifBlank { " " }.take(4000)
        val titleLayout = StaticLayout.Builder.obtain(safeTitle, 0, safeTitle.length, titlePaint, usableWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .build()
        val bodyLayout = StaticLayout.Builder.obtain(safeContent, 0, safeContent.length, bodyPaint, usableWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(10f, 1.24f)
            .build()

        val totalHeight = (padding * 2 + titleLayout.height + 36 + bodyLayout.height + 64).coerceIn(600, 4096)
        val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint().apply {
            color = Color.parseColor("#EAEAEA")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(24f, 24f, (width - 24).toFloat(), (totalHeight - 24).toFloat(), borderPaint)

        var y = padding.toFloat()
        canvas.save()
        canvas.translate(padding.toFloat(), y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 20f

        val dividerPaint = Paint().apply {
            color = Color.parseColor("#3478F6")
            strokeWidth = 4f
        }
        canvas.drawLine(padding.toFloat(), y, (width - padding).toFloat(), y, dividerPaint)
        y += 28f

        canvas.save()
        canvas.translate(padding.toFloat(), y)
        bodyLayout.draw(canvas)
        canvas.restore()

        val dateLabel = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date())
        canvas.drawText("المفكرة • $dateLabel", (width - padding).toFloat(), (totalHeight - 44).toFloat(), footerPaint)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "note_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bitmap.recycle()

        shareCachedFile(context, file, "image/png", "مشاركة الملاحظة كصورة")
        Result.success(file)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun loadArabicTypeface(context: Context, bold: Boolean): Typeface {
        val font = try {
            ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic)
        } catch (_: Exception) {
            null
        }
        return when {
            font != null && bold -> Typeface.create(font, Typeface.BOLD)
            font != null -> font
            bold -> Typeface.DEFAULT_BOLD
            else -> Typeface.DEFAULT
        }
    }

    fun shareCachedFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "file"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    fun validateSafeAttachment(fileName: String, sizeBytes: Int, maxBytes: Int): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in BLOCKED_EXTENSIONS) {
            return "نوع الملف غير مسموح به لأسباب أمنية (.$ext)"
        }
        if (sizeBytes <= 0) {
            return "الملف فارغ أو تعذّرت قراءته"
        }
        if (sizeBytes > maxBytes) {
            val maxMb = String.format(Locale.US, "%.1f", maxBytes / 1_000_000.0)
            return "حجم الملف يتجاوز الحد المتاح حالياً ($maxMb ميجابايت)"
        }
        return null
    }

    fun compressImageBytes(raw: ByteArray, maxDimension: Int = 1280, quality: Int = 78): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply {
            inSampleSize = sample
        }) ?: return raw

        val scale = minOf(
            1f,
            maxDimension.toFloat() / maxOf(decoded.width, decoded.height).coerceAtLeast(1)
        )
        val finalBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else decoded

        val out = ByteArrayOutputStream()
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (finalBitmap !== decoded) finalBitmap.recycle()
        decoded.recycle()
        return out.toByteArray()
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes ب"
            bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f ك.ب", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f م.ب", bytes / (1024.0 * 1024.0))
        }
    }

    fun formatArabicDate(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return SimpleDateFormat("d MMM yyyy • h:mm a", Locale.forLanguageTag("ar")).format(Date(epochMs))
    }

    fun formatShortTime(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return SimpleDateFormat("h:mm a", Locale.forLanguageTag("ar")).format(Date(epochMs))
    }
}
