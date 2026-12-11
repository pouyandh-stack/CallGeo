package com.example.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExcelExporter {

    fun generateExcelXlsxBytes(calls: List<CallRecord>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos, StandardCharsets.UTF_8).use { zos ->
            writeZipEntry(zos, "[Content_Types].xml", contentTypesXml())
            writeZipEntry(zos, "_rels/.rels", rootRelsXml())
            writeZipEntry(zos, "xl/workbook.xml", workbookXml())
            writeZipEntry(zos, "xl/_rels/workbook.xml.rels", workbookRelsXml())
            writeZipEntry(zos, "xl/styles.xml", stylesXml())
            writeZipEntry(zos, "xl/worksheets/sheet1.xml", buildCallsSheetXml(calls))
            writeZipEntry(zos, "xl/worksheets/sheet2.xml", buildAnalyticsSheetXml(calls))
        }
        return baos.toByteArray()
    }

    fun generateExcelXlsxFile(context: Context, calls: List<CallRecord>): File {
        val exportDir = File(context.cacheDir, "exports")
        if (!exportDir.exists()) exportDir.mkdirs()

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(exportDir, "CallGeo_Report_$timestamp.xlsx")
        val bytes = generateExcelXlsxBytes(calls)

        FileOutputStream(file).use { fos ->
            fos.write(bytes)
            fos.flush()
        }
        return file
    }

    fun shareExportedFile(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_SUBJECT, "گزارش اکسل تماس‌ها و موقعیت مکانی - CallGeo")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(intent, "ارسال و ذخیره فایل اکسل (.xlsx)")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    private fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') append(ch)
            }
        }
    }

    private fun cellStr(colRef: String, row: Int, value: String, style: Int = 0): String {
        return """<c r="$colRef$row" t="inlineStr" s="$style"><is><t>${escapeXml(value)}</t></is></c>"""
    }

    private fun cellNum(colRef: String, row: Int, value: Number, style: Int = 0): String {
        return """<c r="$colRef$row" s="$style"><v>$value</v></c>"""
    }

    private fun colName(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.insert(0, ('A' + (i % 26)))
            i = (i / 26) - 1
        }
        return sb.toString()
    }

    private fun buildCallsSheetXml(calls: List<CallRecord>): String {
        val dateFormat = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US)
        val headers = listOf(
            "شناسه", "نام مخاطب", "شماره تماس", "نوع تماس", "تاریخ و ساعت",
            "مدت (ثانیه)", "مدت مکالمه", "استان / منطقه", "آدرس و شهر",
            "اپراتور مخابراتی", "عرض جغرافیایی (Lat)", "طول جغرافیایی (Lng)",
            "یادداشت", "وضعیت رمزنگاری", "هش امنیتی SHA-256"
        )

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<sheetViews><sheetView rightToLeft="1" tabSelected="1" workbookViewId="0"/></sheetViews>""")
        sb.append("""<cols>""")
        val widths = listOf(10, 24, 18, 14, 22, 13, 13, 20, 28, 22, 16, 16, 28, 18, 22)
        widths.forEachIndexed { idx, w ->
            sb.append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
        }
        sb.append("""</cols><sheetData>""")

        // Header Row 1
        sb.append("""<row r="1">""")
        headers.forEachIndexed { idx, h ->
            sb.append(cellStr(colName(idx), 1, h, style = 1))
        }
        sb.append("""</row>""")

        // Data Rows
        calls.forEachIndexed { idx, call ->
            val r = idx + 2
            val dateStr = dateFormat.format(Date(call.timestamp))
            val encStr = if (call.isEncrypted) "AES-256 SQLCipher" else "Standard"
            sb.append("""<row r="$r">""")
            sb.append(cellNum("A", r, call.id))
            sb.append(cellStr("B", r, call.callerName))
            sb.append(cellStr("C", r, call.phoneNumber))
            sb.append(cellStr("D", r, call.callType.titleFa))
            sb.append(cellStr("E", r, dateStr))
            sb.append(cellNum("F", r, call.durationSeconds))
            sb.append(cellStr("G", r, call.formatDuration()))
            sb.append(cellStr("H", r, call.province))
            sb.append(cellStr("I", r, call.locationName))
            sb.append(cellStr("J", r, call.operatorName))
            sb.append(cellNum("K", r, call.latitude))
            sb.append(cellNum("L", r, call.longitude))
            sb.append(cellStr("M", r, call.notes))
            sb.append(cellStr("N", r, encStr))
            sb.append(cellStr("O", r, call.securityHash))
            sb.append("""</row>""")
        }

        sb.append("""</sheetData></worksheet>""")
        return sb.toString()
    }

    private fun buildAnalyticsSheetXml(calls: List<CallRecord>): String {
        val total = calls.size
        val totalSec = calls.sumOf { it.durationSeconds }
        val incoming = calls.count { it.callType == CallType.INCOMING }
        val outgoing = calls.count { it.callType == CallType.OUTGOING }
        val missed = calls.count { it.callType == CallType.MISSED }
        val rejected = calls.count { it.callType == CallType.REJECTED }

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<sheetViews><sheetView rightToLeft="1" workbookViewId="0"/></sheetViews>""")
        sb.append("""<cols><col min="1" max="1" width="32" customWidth="1"/><col min="2" max="2" width="18" customWidth="1"/></cols>""")
        sb.append("""<sheetData>""")

        val summaryRows = listOf(
            "شاخص آماری" to null,
            "مجموع کل تماس‌ها" to total,
            "مجموع مدت مکالمه (ثانیه)" to totalSec,
            "تماس‌های ورودی" to incoming,
            "تماس‌های خروجی" to outgoing,
            "تماس‌های بی‌پاسخ" to missed,
            "تماس‌های رد شده" to rejected
        )

        summaryRows.forEachIndexed { idx, (label, numVal) ->
            val r = idx + 1
            sb.append("""<row r="$r">""")
            if (idx == 0) {
                sb.append(cellStr("A", r, label, style = 1))
                sb.append(cellStr("B", r, "مقدار", style = 1))
            } else {
                sb.append(cellStr("A", r, label))
                sb.append(cellNum("B", r, numVal ?: 0))
            }
            sb.append("""</row>""")
        }

        val provinceStart = summaryRows.size + 2
        sb.append("""<row r="$provinceStart">${cellStr("A", provinceStart, "استان / منطقه", 1)}${cellStr("B", provinceStart, "تعداد تماس", 1)}</row>""")

        val byProvince = calls.groupBy { it.province }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
        byProvince.forEachIndexed { idx, (prov, count) ->
            val r = provinceStart + 1 + idx
            sb.append("""<row r="$r">${cellStr("A", r, prov)}${cellNum("B", r, count)}</row>""")
        }

        sb.append("""</sheetData></worksheet>""")
        return sb.toString()
    }

    private fun contentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="تاریخچه تماس‌ها" sheetId="1" r:id="rId1"/>
    <sheet name="خلاصه آماری" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""

    private fun workbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Tahoma"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Tahoma"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0077B6"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
}
