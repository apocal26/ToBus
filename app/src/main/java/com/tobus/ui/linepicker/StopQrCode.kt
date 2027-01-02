package com.tobus.ui.linepicker

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.tobus.data.model.transit.StopSearchEntry

private val STOP_ADDRESS = Regex("""^(?:https?://)?(?:[a-z0-9-]+\.)*gtt\.to\.it(?::\d+)?/[^?#\s]*\?([^#\s]+)""", RegexOption.IGNORE_CASE)
private val STOP_NUMBER = Regex("""\d{1,5}""")

/**
 * The stop number in the QR code of a GTT sign: `gtt.to.it/cms/percorari/arrivi?palina=1254` or `m.gtt.to.it/m/it/arrivi.jsp?n=1254`.
 * Only the number is taken. The address is never opened, and anything else, another site with the same words included, is null.
 */
internal fun stopCodeFromQr(text: String): String? {
    val query = STOP_ADDRESS.find(text.trim())?.groupValues?.get(1) ?: return null
    val values = query.split('&').associate { it.substringBefore('=').lowercase() to it.substringAfter('=', "") }
    val number = (values["palina"] ?: values["n"])?.takeIf(STOP_NUMBER::matches) ?: return null
    return number.trimStart('0').ifEmpty { null }
}

/** The stop with exactly the number read: the search also gives the ones whose number only begins like it. */
internal fun scannedStop(code: String, results: List<StopSearchEntry>): StopSearchEntry? =
    results.firstOrNull { it.stopCode.ifBlank { it.stopId }.trimStart('0') == code }

/** The text of the QR code in a camera picture, of which only the brightness is read, or null. */
internal fun qrTextIn(luminance: ByteArray, width: Int, height: Int): String? = try {
    val picture = PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false)
    QRCodeReader().decode(
        BinaryBitmap(HybridBinarizer(picture)),
        mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)),
    ).text
} catch (_: ReaderException) {
    null
}
