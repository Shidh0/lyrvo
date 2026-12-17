package com.lyrvo.app.ui

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Album art for one song: the picture, a tiny copy for the blurred backdrop, and a colour taken from it. */
class ArtEntry(val image: ImageBitmap?, val small: ImageBitmap?, val tint: Color, val bytes: Int)

/** Loads art from the song file (embedded picture or the system thumbnail) and keeps recent ones in memory. */
object ArtLoader {
    private val cache = object : LruCache<String, ArtEntry>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ArtEntry): Int = value.bytes
    }
    // At most a few pictures are read from storage at the same time while a list scrolls.
    private val gate = Semaphore(3)
    private val EMPTY_TINT = Color(0xFF2A2A2A)

    fun peek(id: String?, px: Int): ArtEntry? = if (id == null) null else cache.get("$id@$px")

    suspend fun load(context: Context, id: String, px: Int): ArtEntry {
        val key = "$id@$px"
        cache.get(key)?.let { return it }
        val entry = gate.withPermit { withContext(Dispatchers.IO) { build(context, id, px) } }
        cache.put(key, entry)
        return entry
    }

    private fun build(context: Context, id: String, px: Int): ArtEntry {
        return try {
            val raw = decode(context, id, px) ?: return ArtEntry(null, null, EMPTY_TINT, 1)
            val bmp = if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) else raw
            // The blurred backdrop is only made for the big sizes; list thumbnails do not need it.
            val backdrop = if (px >= 300) makeBackdrop(bmp) else null
            ArtEntry(bmp.asImageBitmap(), backdrop, tintOf(bmp), bmp.byteCount)
        } catch (e: Exception) {
            ArtEntry(null, null, EMPTY_TINT, 1)
        }
    }

    private fun decode(context: Context, id: String, px: Int): Bitmap? {
        val songId = id.toLongOrNull() ?: return null
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                return context.contentResolver.loadThumbnail(uri, Size(px, px), null)
            } catch (e: Exception) {
                // No system thumbnail: try the picture inside the file below.
            }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture
            if (bytes == null) null else decodeScaled(bytes, px)
        } catch (e: Exception) {
            null
        } finally {
            try { retriever.release() } catch (e: Exception) { }
        }
    }

    private fun decodeScaled(bytes: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    /**
     * A smooth backdrop from the art, like the Better Lyrics theme: heavy blur, a little brighter colours
     * (saturation 125 %), darker (brightness about 75 %), and a touch of noise so dark gradients do not band.
     */
    private fun makeBackdrop(bmp: Bitmap): ImageBitmap {
        val w = 128
        val h = 128
        val tiny = Bitmap.createScaledBitmap(bmp, w, h, true)
        var px = IntArray(w * h)
        tiny.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { px = boxBlur(px, w, h, 10) }
        val noise = Random(7)
        for (i in px.indices) {
            val c = px[i]
            val r = ((c shr 16) and 255).toFloat()
            val g = ((c shr 8) and 255).toFloat()
            val b = (c and 255).toFloat()
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            fun adjust(v: Float): Int =
                (((luma + (v - luma) * 1.25f) * 0.75f) + noise.nextInt(-1, 2)).coerceIn(0f, 255f).toInt()
            px[i] = (0xFF shl 24) or (adjust(r) shl 16) or (adjust(g) shl 8) or adjust(b)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** One pass of a box blur in both directions; edges repeat. */
    private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val tmp = IntArray(src.size)
        val out = IntArray(src.size)
        val n = 2 * radius + 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                for (k in -radius..radius) {
                    val c = src[y * w + (x + k).coerceIn(0, w - 1)]
                    r += (c shr 16) and 255
                    g += (c shr 8) and 255
                    b += c and 255
                }
                tmp[y * w + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                for (k in -radius..radius) {
                    val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                    r += (c shr 16) and 255
                    g += (c shr 8) and 255
                    b += c and 255
                }
                out[y * w + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return out
    }

    /** A rich, fairly dark colour from the average of the picture, used behind the player. */
    private fun tintOf(bmp: Bitmap): Color {
        val tiny = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(bmp, 64, 64, true), 12, 12, true)
        var r = 0L
        var g = 0L
        var b = 0L
        for (y in 0 until 12) {
            for (x in 0 until 12) {
                val p = tiny.getPixel(x, y)
                r += AndroidColor.red(p)
                g += AndroidColor.green(p)
                b += AndroidColor.blue(p)
            }
        }
        val n = 144
        val hsv = FloatArray(3)
        AndroidColor.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
        // Grey pictures stay grey; coloured ones get a richer colour.
        if (hsv[1] >= 0.12f) hsv[1] = hsv[1].coerceIn(0.35f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.35f, 0.6f)
        return Color(AndroidColor.HSVToColor(hsv))
    }
}

/** The art for a song id, or null while it loads or when the song has none. */
@Composable
fun rememberArt(songId: String?, px: Int): ArtEntry? {
    val context = LocalContext.current.applicationContext
    val entry by produceState<ArtEntry?>(ArtLoader.peek(songId, px), songId, px) {
        value = ArtLoader.peek(songId, px)
        if (value == null && songId != null) value = ArtLoader.load(context, songId, px)
    }
    return entry
}

/** Rounded album art; a music note on a soft tile when the song has no picture. */
@Composable
fun ArtImage(songId: String?, modifier: Modifier = Modifier, px: Int = 160, corner: Dp = 10.dp) {
    val entry = rememberArt(songId, px)
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val img = entry?.image
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

/** Full-screen blurred, colourful backdrop made from the song's art; fades when the song changes. */
@Composable
fun ArtBackground(songId: String?, modifier: Modifier = Modifier) {
    val entry = rememberArt(songId, 320)
    val tint by animateColorAsState(entry?.tint ?: Color(0xFF202020), tween(700), label = "artTint")
    Box(modifier.background(Color.Black)) {
        Crossfade(targetState = entry?.small, animationSpec = tween(1500), label = "artBackdrop") { small ->
            if (small != null) {
                // A 128 px copy, already blurred, stretched over the screen: smooth on every Android version.
                Image(
                    bitmap = small,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
        DriftingGlow(tint)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        tint.copy(alpha = 0.18f),
                        Color.Black.copy(alpha = 0.3f),
                        Color.Black.copy(alpha = 0.62f),
                    ),
                ),
            ),
        )
    }
}
