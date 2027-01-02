package com.tobus.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.tobus.ui.linepicker.qrTextIn
import com.tobus.ui.linepicker.stopCodeFromQr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StopQrCodeTest {
    @Test
    fun bothAddressesOfGttGiveTheStopNumber() {
        assertEquals("1254", stopCodeFromQr("http://www.gtt.to.it/cms/percorari/arrivi?palina=1254"))
        assertEquals("1254", stopCodeFromQr("gtt.to.it/cms/percorari/arrivi?view=x&palina=1254&bacino=U"))
        assertEquals("386", stopCodeFromQr("HTTPS://m.gtt.to.it/m/it/arrivi.jsp?n=0386"))
    }

    @Test
    fun anythingElseOpensNothing() {
        listOf(
            "",
            "1254",
            "https://example.com/arrivi?palina=1254",
            "https://gtt.to.it.example.com/arrivi?palina=1254",
            "https://example.com/?u=gtt.to.it/arrivi?palina=1254",
            "https://notgtt.to.it/arrivi?palina=1254",
            "https://www.gtt.to.it/cms/",
            "https://www.gtt.to.it/cms/arrivi?palina=12b4",
            "https://www.gtt.to.it/cms/arrivi?palina=123456",
        ).forEach { assertNull(it, stopCodeFromQr(it)) }
    }

    /** From a picture as the camera gives it: dark code on grey, and a grey wall with no code. */
    @Test
    fun theCodeIsReadFromTheBrightnessOfAPicture() {
        val address = "http://www.gtt.to.it/cms/percorari/arrivi?palina=1254"
        val code = QRCodeWriter().encode(address, BarcodeFormat.QR_CODE, 300, 300)
        val picture = ByteArray(640 * 480 * 3 / 2) { 200.toByte() }
        for (y in 0 until 300) for (x in 0 until 300) if (code[x, y]) picture[(y + 90) * 640 + x + 170] = 40
        assertEquals(address, qrTextIn(picture, 640, 480))
        assertNull(qrTextIn(ByteArray(640 * 480 * 3 / 2) { 120 }, 640, 480))
    }
}
