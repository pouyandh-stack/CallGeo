package com.example

import com.example.data.export.ExcelExporter
import com.example.data.export.PdfReportExporter
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.SosAlert
import com.example.data.model.normalizePhoneForBeacon
import com.example.data.telecom.TelecomPrefixLookup
import com.example.device.LocationTracker
import com.example.security.SecurityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class ExampleUnitTest {
    @Test
    fun testDistanceAndFormattingHelpers() {
        val distMeters = LocationTracker.distanceMeters(35.6892, 51.3890, 35.7000, 51.4000)
        assertTrue(distMeters in 1545.0..1575.0)
        assertEquals(0.0, LocationTracker.distanceMeters(35.6892, 51.3890, 35.6892, 51.3890), 0.001)
        assertEquals("3.4 متر", LocationTracker.formatDistanceFa(3.42))
        assertEquals("450 متر", LocationTracker.formatDistanceFa(450.2))
        assertEquals("2.50 کیلومتر", LocationTracker.formatDistanceFa(2500.0))
        val bearing = LocationTracker.bearingDegrees(35.6892, 51.3890, 35.7000, 51.4000)
        assertEquals("شمال شرقی", LocationTracker.bearingLabelFa(bearing))
    }

    @Test
    fun testPdfSummaryHeaderCounts() {
        val sample = listOf(
            CallRecord(1, "c1", "A", "09121112233", CallType.INCOMING, 1000L, 120, 35.6, 51.3, "تهران", "تهران", "همراه اول"),
            CallRecord(2, "c2", "B", "09351112233", CallType.OUTGOING, 2000L, 60, 35.7, 51.4, "تهران", "تهران", "ایرانسل")
        )
        val summary = PdfReportExporter.buildSummaryHeader(sample)
        assertTrue(summary.contains("کل: 2"))
        assertTrue(summary.contains("ورودی: 1"))
        assertTrue(summary.contains("خروجی: 1"))
    }

    @Test
    fun testNormalizePhoneForBeacon() {
        assertEquals("09123456789", normalizePhoneForBeacon("+98 912-345-6789"))
        assertEquals("09123456789", normalizePhoneForBeacon("00989123456789"))
        assertEquals("09123456789", normalizePhoneForBeacon("09123456789"))
    }

    @Test
    fun testTehranLandlinePrefixLookup() {
        val result = TelecomPrefixLookup.lookupNumber("02188776655")
        assertEquals("تهران", result.province)
        assertEquals("تهران", result.city)
        assertEquals("مخابرات استان تهران", result.operatorName)
    }

    @Test
    fun testIsfahanLandlinePrefixLookup() {
        val result = TelecomPrefixLookup.lookupNumber("03132224455")
        assertEquals("اصفهان", result.province)
        assertEquals("اصفهان", result.city)
    }

    @Test
    fun testMobileMciPrefixLookup() {
        val result = TelecomPrefixLookup.lookupNumber("09121112233")
        assertEquals("تهران و البرز", result.province)
        assertTrue(result.operatorName.contains("همراه اول"))
    }

    @Test
    fun testMobileIrancellPrefixLookup() {
        val result = TelecomPrefixLookup.lookupNumber("09351234567")
        assertTrue(result.operatorName.contains("ایرانسل"))
    }

    @Test
    fun testSecurityManagerTotpAndPin() {
        assertTrue(SecurityManager.verifyPin("1234"))
        assertFalse(SecurityManager.verifyPin("9999"))
        val code = SecurityManager.getActiveTwoFactorCode()
        assertNotNull(code)
        assertEquals(6, code.length)
        assertTrue(SecurityManager.verifyTwoFactorCode(code))
    }

    @Test
    fun testExcelXlsxExporterGeneratesValidArchive() {
        val sampleCalls = listOf(
            CallRecord(
                id = 1,
                cloudId = "c1",
                callerName = "تست دفتر مرکزی",
                phoneNumber = "02188776655",
                callType = CallType.OUTGOING,
                timestamp = 1765350000000L,
                durationSeconds = 95,
                latitude = 35.6892,
                longitude = 51.3890,
                locationName = "تهران، ولیعصر",
                province = "تهران",
                operatorName = "مخابرات استان تهران",
                securityHash = "abc123def456"
            )
        )
        val bytes = ExcelExporter.generateExcelXlsxBytes(sampleCalls)
        assertTrue(bytes.isNotEmpty())
        val entries = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.contains("[Content_Types].xml"))
        assertTrue(entries.contains("xl/workbook.xml"))
        assertTrue(entries.contains("xl/worksheets/sheet1.xml"))
        assertTrue(entries.contains("xl/worksheets/sheet2.xml"))
    }

    @Test
    fun testSosAlertHelpers() {
        val alert = SosAlert(
            id = "sos_1",
            senderUid = "u1",
            senderName = "کاربر",
            senderPhone = "09121112233",
            guardianPhone = "09127776655",
            latitude = 35.6892,
            longitude = 51.3890,
            photo1B64 = "aGVsbG8=",
            photo2B64 = "",
            photo3B64 = "d29ybGQ="
        )
        assertEquals(2, alert.photoBase64List().size)
        assertEquals("https://maps.google.com/?q=35.6892,51.389", alert.googleMapsUrl())
    }
}
