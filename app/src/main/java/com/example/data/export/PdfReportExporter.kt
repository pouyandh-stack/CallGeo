package com.example.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f

    fun buildSummaryHeader(calls: List<CallRecord>): String {
        val incoming = calls.count { it.callType == CallType.INCOMING }
        val outgoing = calls.count { it.callType == CallType.OUTGOING }
        val missed = calls.count { it.callType == CallType.MISSED || it.callType == CallType.REJECTED }
        val totalMins = calls.sumOf { it.durationSeconds } / 60
        return "کل: ${calls.size} | ورودی: $incoming | خروجی: $outgoing | بی‌پاسخ: $missed | مجموع: ${totalMins} دقیقه"
    }

    fun generatePdfFile(context: Context, calls: List<CallRecord>): File {
        val exportDir = File(context.cacheDir, "exports")
        if (!exportDir.exists()) exportDir.mkdirs()

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(exportDir, "CallGeo_Report_$stamp.pdf")

        val pdf = PdfDocument()
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A1128")
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0077B6")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 9.5f
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 8.5f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val headerBgPaint = Paint().apply {
            color = Color.parseColor("#E0F2FE")
        }

        val dateFmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
        var canvas = page.canvas

        fun drawHeader(c: android.graphics.Canvas, pageIdx: Int) {
            c.drawRect(MARGIN, 24f, PAGE_WIDTH - MARGIN, 86f, headerBgPaint)
            c.drawText("CallGeo — گزارش رسمی تماس‌ها و موقعیت GPS", MARGIN + 10f, 46f, titlePaint)
            c.drawText(buildSummaryHeader(calls), MARGIN + 10f, 64f, subtitlePaint)
            c.drawText("تاریخ گزارش: ${dateFmt.format(Date())} | صفحه $pageIdx", MARGIN + 10f, 78f, metaPaint)
        }

        drawHeader(canvas, pageNum)
        var y = 108f

        if (calls.isEmpty()) {
            canvas.drawText("هیچ تماسی در بازه انتخابی ثبت نشده است.", MARGIN, y, bodyPaint)
        } else {
            calls.forEachIndexed { idx, call ->
                if (y > PAGE_HEIGHT - 84f) {
                    pdf.finishPage(page)
                    pageNum++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
                    canvas = page.canvas
                    drawHeader(canvas, pageNum)
                    y = 108f
                }

                val line1 = "${idx + 1}. ${call.callerName} (${call.phoneNumber}) — ${call.callType.titleFa} | ${call.formatDuration()} | ${dateFmt.format(Date(call.timestamp))}"
                val line2 = "موقعیت: ${call.province} • ${call.locationName.take(65)} | اپراتور: ${call.operatorName}"
                val coords = String.format(Locale.US, "%.5f, %.5f", call.latitude, call.longitude)
                val notesPart = if (call.notes.isNotBlank()) " | یادداشت: ${call.notes.take(45)}" else ""
                val line3 = "GPS: $coords | SHA-256: ${call.securityHash.take(12)}$notesPart"

                canvas.drawText(line1.take(92), MARGIN, y, bodyPaint)
                canvas.drawText(line2.take(96), MARGIN + 10f, y + 13f, metaPaint)
                canvas.drawText(line3.take(96), MARGIN + 10f, y + 25f, metaPaint)
                canvas.drawLine(MARGIN, y + 32f, PAGE_WIDTH - MARGIN, y + 32f, linePaint)
                y += 44f
            }
        }

        pdf.finishPage(page)
        FileOutputStream(file).use { fos ->
            pdf.writeTo(fos)
            fos.flush()
        }
        pdf.close()
        return file
    }

    fun sharePdfFile(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, "گزارش رسمی PDF تماس‌ها و موقعیت مکانی - CallGeo")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "ارسال یا چاپ گزارش PDF")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
