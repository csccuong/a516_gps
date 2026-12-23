package com.geotrack.phonelocation.gpstracker.util

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

object QrCodeUtils {

    private const val INVITE_SCHEME = "gpstracker"
    private const val INVITE_HOST = "join"
    private val CODE_REGEX = Regex("^[A-Z0-9]{6}$")

    fun buildInvitePayload(inviteCode: String): String {
        val clean = inviteCode.trim().uppercase()
        return "$INVITE_SCHEME://$INVITE_HOST?code=$clean"
    }

    fun buildShareMessage(appName: String, packageName: String, circleName: String, inviteCode: String): String {
        val clean = inviteCode.trim().uppercase()
        val deepLink = buildInvitePayload(clean)
        val storeUrl = "https://play.google.com/store/apps/details?id=$packageName"
        return "$appName\nJoin my circle \"$circleName\"!\nInvite Code: $clean\nJoin directly: $deepLink\nDownload app: $storeUrl"
    }

    /**
     * Parses a scanned QR string, deep link URI, or pasted invite text and extracts the 6-char alphanumeric code.
     */
    fun extractInviteCode(rawInput: String?): String? {
        if (rawInput.isNullOrBlank()) return null
        val trimmed = rawInput.trim()

        // 1. Direct 6-char code
        val directUpper = trimmed.uppercase()
        if (CODE_REGEX.matches(directUpper)) return directUpper

        // 2. Query parameter (?code=23A557) — works across single-line URIs and multi-line share text
        val queryMatch = Regex("[?&]code=([A-Za-z0-9]{6})(?![A-Za-z0-9])").find(trimmed)
        if (queryMatch != null) {
            return queryMatch.groupValues[1].uppercase()
        }

        // 3. Android Uri fallback
        runCatching {
            val uri = Uri.parse(trimmed)
            val param = uri.getQueryParameter("code")?.trim()?.uppercase()
            if (param != null && CODE_REGEX.matches(param)) return param
        }

        // 4. Explicit labeled invite code ("Invite Code: 23A557")
        val labeledMatch = Regex(
            "invite\\s*code\\s*[:#\\-]?\\s*([A-Za-z0-9]{6})(?![A-Za-z0-9])",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (labeledMatch != null) {
            return labeledMatch.groupValues[1].uppercase()
        }

        // 5. Fallback inside arbitrary text: prefer alphanumeric tokens containing a digit over plain English words
        val alnumWithDigit = Regex("\\b(?=[A-Z0-9]*[0-9])[A-Z0-9]{6}\\b").find(directUpper)
        if (alnumWithDigit != null) return alnumWithDigit.groupValues[0]

        val match = Regex("\\b([A-Z0-9]{6})\\b").find(directUpper)
        return match?.groupValues?.getOrNull(1)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = bitMatrix.width
            val height = bitMatrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }
}
