package com.geotrack.phonelocation.gpstracker.util

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.graphics.scale
import com.geotrack.phonelocation.gpstracker.R
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.min

/**
 * Handles real user avatar photo compression/decoding and default lavender initials avatars.
 *
 * Storage format in `UserProfile.avatar` (Firebase Realtime Database + local cache):
 * - Real uploaded photo: `"data:image/jpeg;base64,<base64>"` (~8–20 KB square 200x200 JPEG)
 * - Default initials avatar: `"avatar_default"` (or blank / legacy `"avatar_1".."avatar_9"`)
 */
object AvatarUtils {

    private const val TAG = "AvatarUtils"
    const val AVATAR_DEFAULT = "avatar_default"
    const val DATA_URI_PREFIX = "data:image/jpeg;base64,"
    private const val DATA_IMAGE_GENERIC_PREFIX = "data:image/"

    private const val TARGET_AVATAR_PX = 200
    private const val MAX_DECODE_DIMENSION = 480
    private const val MAX_JPEG_BYTES = 20_000
    private const val MAX_ALLOWED_BASE64_LENGTH = 120_000

    private const val DEFAULT_BG_COLOR = 0xFFEAE9FC.toInt()
    private const val DEFAULT_STROKE_COLOR = 0xFFD9D6FA.toInt()
    private const val DEFAULT_TEXT_COLOR = 0xFF5250D3.toInt()

    private val decodedBitmapCache = object : LruCache<String, Bitmap>(32) {}

    @Volatile
    private var cachedBoldTypeface: Typeface? = null

    fun isCustomPhoto(avatar: String?): Boolean {
        if (avatar.isNullOrBlank()) return false
        return avatar.startsWith(DATA_IMAGE_GENERIC_PREFIX) && avatar.contains(";base64,")
    }

    /**
     * Compact, deterministic signature suitable as an icon/marker cache key
     * (avoids storing 15 KB Base64 strings as map keys).
     */
    fun buildCacheSignature(avatar: String?, displayName: String?): String {
        return if (isCustomPhoto(avatar)) {
            val raw = avatar!!
            "photo_${raw.hashCode()}_${raw.length}"
        } else {
            val initials = extractInitials(displayName)
            if (initials.isNotEmpty()) "init_$initials" else "default_icon"
        }
    }

    /**
     * Extracts 1–2 uppercase initials from a display name.
     * - `"Nguyễn Văn Cường"` -> `"NC"`
     * - `"Minh Anh"` -> `"MA"`
     * - `"Cường"` -> `"C"`
     * - `"User Pixel 8"` -> `"UP"` (prefers letter-bearing tokens over trailing digits)
     * - Blank or symbols-only -> `""` (triggers default person silhouette fallback)
     */
    fun extractInitials(displayName: String?): String {
        val trimmed = displayName?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""

        val tokens = trimmed
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ""

        val letterChars = tokens.mapNotNull { token ->
            token.firstOrNull { it.isLetter() }
        }
        if (letterChars.size >= 2) {
            val first = letterChars.first().toString().uppercase(Locale.getDefault())
            val last = letterChars.last().toString().uppercase(Locale.getDefault())
            return "$first$last"
        }
        if (letterChars.size == 1) {
            return letterChars.first().toString().uppercase(Locale.getDefault())
        }

        val digitChars = tokens.mapNotNull { token ->
            token.firstOrNull { it.isDigit() }
        }
        if (digitChars.isNotEmpty()) {
            return digitChars.first().toString()
        }
        return ""
    }

    /**
     * Creates a circular Drawable for any avatar:
     * 1. Real uploaded photo -> circular-clipped cached Bitmap drawable.
     * 2. Default with non-empty initials -> lavender circle with centered bold initials.
     * 3. Blank/emoji-only name -> original `ic_avatar_default` lavender silhouette.
     */
    fun createAvatarDrawable(
        context: Context,
        avatar: String?,
        displayName: String? = null
    ): Drawable {
        if (isCustomPhoto(avatar)) {
            val bitmap = decodeCustomAvatarBitmap(avatar!!)
            if (bitmap != null) {
                return RoundedBitmapDrawableFactory.create(context.resources, bitmap).apply {
                    isCircular = true
                    setAntiAlias(true)
                }
            }
        }

        val initials = extractInitials(displayName)
        if (initials.isNotEmpty()) {
            val typeface = resolveBoldTypeface(context)
            return InitialsAvatarDrawable(initials, typeface)
        }

        return ContextCompat.getDrawable(context, R.drawable.ic_avatar_default)
            ?: InitialsAvatarDrawable("?", resolveBoldTypeface(context))
    }

    /**
     * Decodes a Base64 data URI avatar into a cached square Bitmap.
     */
    fun decodeCustomAvatarBitmap(avatar: String): Bitmap? {
        if (!isCustomPhoto(avatar)) return null
        if (avatar.length > MAX_ALLOWED_BASE64_LENGTH) return null

        val key = "${avatar.hashCode()}_${avatar.length}"
        synchronized(decodedBitmapCache) {
            decodedBitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        }

        val base64Part = avatar.substringAfter(";base64,", "")
        if (base64Part.isBlank()) return null

        val bitmap = runCatching {
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull() ?: return null

        synchronized(decodedBitmapCache) {
            decodedBitmapCache.put(key, bitmap)
        }
        return bitmap
    }

    /**
     * Loads a user-picked photo URI off the main thread, fixes EXIF rotation,
     * center-crops to a 200x200 square, compresses to a lightweight JPEG (~8–20 KB),
     * and returns a Firebase-ready Base64 data URI (`data:image/jpeg;base64,...`).
     */
    fun encodeAvatarUriToDataUri(context: Context, uri: Uri): String? {
        return runCatching {
            val oriented = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { decodeOrientedBitmapApi28(context, uri) }
                    .onFailure { Log.w(TAG, "ImageDecoder failed, falling back to BitmapFactory", it) }
                    .getOrNull()
                    ?: decodeOrientedBitmapLegacy(context, uri)
            } else {
                decodeOrientedBitmapLegacy(context, uri)
            } ?: return null

            // Center-crop to 1:1 square
            val cropSize = min(oriented.width, oriented.height)
            if (cropSize <= 0) {
                oriented.recycle()
                return null
            }
            val cropX = ((oriented.width - cropSize) / 2).coerceAtLeast(0)
            val cropY = ((oriented.height - cropSize) / 2).coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(oriented, cropX, cropY, cropSize, cropSize)
            if (cropped !== oriented) {
                oriented.recycle()
            }

            // Scale smoothly to target avatar resolution
            val scaled = if (cropped.width != TARGET_AVATAR_PX || cropped.height != TARGET_AVATAR_PX) {
                cropped.scale(TARGET_AVATAR_PX, TARGET_AVATAR_PX).also {
                    if (it !== cropped) cropped.recycle()
                }
            } else {
                cropped
            }

            // Flatten alpha onto lavender background so transparent PNGs don't turn black in JPEG
            val finalBitmap = if (scaled.hasAlpha()) {
                Bitmap.createBitmap(TARGET_AVATAR_PX, TARGET_AVATAR_PX, Bitmap.Config.ARGB_8888).also { flat ->
                    val canvas = Canvas(flat)
                    canvas.drawColor(DEFAULT_BG_COLOR)
                    canvas.drawBitmap(scaled, 0f, 0f, null)
                    scaled.recycle()
                }
            } else {
                scaled
            }

            // Compress adaptively so Realtime Database payload stays compact (~8–20 KB)
            var quality = 82
            var jpegBytes: ByteArray
            val out = ByteArrayOutputStream()
            while (true) {
                out.reset()
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                jpegBytes = out.toByteArray()
                if (jpegBytes.size <= MAX_JPEG_BYTES || quality <= 45) {
                    break
                }
                quality -= 10
            }

            val dataUri = DATA_URI_PREFIX + Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            // Warm cache immediately so the UI renders zero-latency after picking
            val key = "${dataUri.hashCode()}_${dataUri.length}"
            synchronized(decodedBitmapCache) {
                decodedBitmapCache.put(key, finalBitmap)
            }
            dataUri
        }.onFailure { e ->
            Log.e(TAG, "Failed to encode avatar photo uri=$uri", e)
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeOrientedBitmapApi28(context: Context, uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val minSide = min(w, h)
            if (minSide > MAX_DECODE_DIMENSION) {
                val scale = MAX_DECODE_DIMENSION.toFloat() / minSide.toFloat()
                val targetW = (w * scale).toInt().coerceAtLeast(TARGET_AVATAR_PX)
                val targetH = (h * scale).toInt().coerceAtLeast(TARGET_AVATAR_PX)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    private fun decodeOrientedBitmapLegacy(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver

        // 1. Read bounds without allocating full pixel buffer.
        // Important: decodeStream ALWAYS returns null when inJustDecodeBounds = true.
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        // 2. Compute power-of-2 downsampling factor
        var inSampleSize = 1
        val minSide = min(srcW, srcH)
        while (minSide / (inSampleSize * 2) >= MAX_DECODE_DIMENSION) {
            inSampleSize *= 2
        }

        // 3. Decode sampled bitmap
        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        // 4. Correct EXIF orientation (handles portrait camera photos cleanly on API 24+)
        @SuppressLint("ExifInterface")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val oriented = applyExifOrientation(sampled, orientation)
        if (oriented !== sampled) {
            sampled.recycle()
        }
        return oriented
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun resolveBoldTypeface(context: Context): Typeface {
        cachedBoldTypeface?.let { return it }
        val loaded = runCatching {
            ResourcesCompat.getFont(context, R.font.lufga_bold)
        }.getOrNull() ?: Typeface.DEFAULT_BOLD
        cachedBoldTypeface = loaded
        return loaded
    }

    /**
     * Vector-sharp circular lavender drawable displaying centered uppercase initials.
     * Matches the exact `#EAE9FC` / `#5250D3` palette of `ic_avatar_default`.
     */
    class InitialsAvatarDrawable(
        private val initials: String,
        typeface: Typeface?
    ) : Drawable() {

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DEFAULT_BG_COLOR
            style = Paint.Style.FILL
        }

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DEFAULT_STROKE_COLOR
            style = Paint.Style.STROKE
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DEFAULT_TEXT_COLOR
            textAlign = Paint.Align.CENTER
            this.typeface = typeface ?: Typeface.DEFAULT_BOLD
        }

        override fun getIntrinsicWidth(): Int = TARGET_AVATAR_PX

        override fun getIntrinsicHeight(): Int = TARGET_AVATAR_PX

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return

            val diameter = min(w, h)
            val cx = b.left + w / 2f
            val cy = b.top + h / 2f
            val radius = diameter / 2f

            canvas.drawCircle(cx, cy, radius, bgPaint)

            val strokeWidth = (diameter * 0.025f).coerceAtLeast(1f)
            strokePaint.strokeWidth = strokeWidth
            canvas.drawCircle(cx, cy, radius - strokeWidth / 2f, strokePaint)

            val ratio = if (initials.length <= 1) 0.44f else 0.37f
            textPaint.textSize = diameter * ratio
            val fm = textPaint.fontMetrics
            val baselineY = cy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(initials, cx, baselineY, textPaint)
        }

        override fun setAlpha(alpha: Int) {
            bgPaint.alpha = alpha
            strokePaint.alpha = alpha
            textPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
            strokePaint.colorFilter = colorFilter
            textPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
