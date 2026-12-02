package com.oddf0x.halynmotion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Shared launcher/preview geometry, independent of the source background image. */
internal data class ImagePose(
    val x: Float = .5f, val y: Float = .45f, val zoom: Float = 1f,
    val angle: Float = 0f, val opacity: Float = 1f
) {
    private fun Float.finite(default: Float) = if (isFinite()) this else default
    fun safe() = ImagePose(x.finite(.5f).coerceIn(.02f, .98f),
        y.finite(.45f).coerceIn(.02f, .98f), zoom.finite(1f).coerceIn(.20f, 3f),
        ((angle.finite(0f) + 180f) % 360f + 360f) % 360f - 180f,
        opacity.finite(1f).coerceIn(0f, 1f))

    fun layout(width: Float, height: Float, aspect: Float): ImageLayout {
        val p = safe()
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        val ratio = aspect.takeIf { it.isFinite() && it > 0f } ?: 1f
        val pictureWidth = min(w * .56f, h * .48f * ratio) * p.zoom
        return ImageLayout(w * p.x, h * p.y, pictureWidth, pictureWidth / ratio, p.angle)
    }
}

internal data class ImageLayout(val x: Float, val y: Float, val width: Float, val height: Float, val angle: Float) {
    private val radians get() = Math.toRadians(angle.toDouble())
    fun hit(px: Float, py: Float, outset: Float): Boolean {
        val dx = px - x
        val dy = py - y
        return abs(dx * cos(radians) + dy * sin(radians)) <= width / 2f + outset &&
            abs(-dx * sin(radians) + dy * cos(radians)) <= height / 2f + outset
    }
    fun handle(bottom: Boolean): Pair<Float, Float> {
        val dx = width / 2f
        val dy = height / 2f * if (bottom) 1f else -1f
        return (x + dx * cos(radians) - dy * sin(radians)).toFloat() to
            (y + dx * sin(radians) + dy * cos(radians)).toFloat()
    }
}

internal data class StudioImage(val id: String, val aspect: Float, val pose: ImagePose)

internal class StudioImageStore(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = ctx.getSharedPreferences("halyn_motion_settings", Context.MODE_PRIVATE)
    private val dir get() = File(ctx.filesDir, "studio_images")
    private fun file(id: String) = File(dir, "$id.webp")

    fun load(): List<StudioImage> = runCatching {
        val arr = JSONArray(prefs.getString(KEY, "[]").orEmpty())
        (0 until min(arr.length(), LIMIT)).mapNotNull { i ->
            val j = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = j.optString("id")
            if (!ID.matches(id) || !file(id).isFile) return@mapNotNull null
            val aspect = j.optDouble("aspect", 1.0).toFloat()
            if (!aspect.isFinite() || aspect <= 0f) return@mapNotNull null
            StudioImage(id, aspect, ImagePose(j.optDouble("x", .5).toFloat(),
                j.optDouble("y", .45).toFloat(), j.optDouble("zoom", 1.0).toFloat(),
                j.optDouble("angle", 0.0).toFloat(), j.optDouble("opacity", 1.0).toFloat()).safe())
        }
    }.getOrDefault(emptyList())

    /** A replacement inherits its canvas transform and stacking slot. Run off the UI thread. */
    fun install(uri: Uri, replaceId: String?): StudioImage? {
        if (replaceId == null && load().size >= LIMIT) return null
        val id = UUID.randomUUID().toString()
        var bitmap: Bitmap? = null
        var staged: File? = null
        return try {
            val b = decode(ImageDecoder.createSource(ctx.contentResolver, uri))
            bitmap = b
            dir.mkdirs()
            val pending = File.createTempFile("studio_layer_", ".webp", dir)
            staged = pending
            FileOutputStream(pending).use { stream ->
                if (!b.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, stream)) return null
                stream.fd.sync()
            }
            synchronized(LOCK) {
                val items = load()
                val old = items.firstOrNull { it.id == replaceId }
                if ((replaceId != null && old == null) || (old == null && items.size >= LIMIT)) return null
                if (!pending.renameTo(file(id))) return null
                val pose = old?.pose ?: ImagePose(y = (.45f + items.size * .075f).coerceAtMost(.85f))
                val item = StudioImage(id, b.width / b.height.toFloat(), pose)
                // Persist the index before deleting the old image, so interrupted
                // replacements never leave a missing layer on the next launch.
                if (!save(if (old == null) items + item else items.map { if (it.id == old.id) item else it })) {
                    file(id).delete()
                    return null
                }
                old?.let { file(it.id).delete() }
                item
            }
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
            staged?.delete()
        }
    }

    fun update(id: String, pose: ImagePose) = synchronized(LOCK) {
        val items = load()
        if (items.any { it.id == id }) save(items.map { if (it.id == id) it.copy(pose = pose.safe()) else it })
    }

    fun reorder(id: String, towardsFront: Boolean) = synchronized(LOCK) {
        val items = load().toMutableList()
        val index = items.indexOfFirst { it.id == id }
        val target = index + if (towardsFront) 1 else -1
        if (index in items.indices && target in items.indices) {
            val item = items.removeAt(index)
            items.add(target, item)
            save(items)
        }
    }

    fun remove(id: String) = synchronized(LOCK) {
        val items = load()
        if (items.any { it.id == id } && save(items.filterNot { it.id == id })) file(id).delete()
    }

    private fun save(items: List<StudioImage>): Boolean {
        val arr = JSONArray()
        items.forEach {
            val p = it.pose.safe()
            arr.put(JSONObject().put("id", it.id).put("aspect", it.aspect.toDouble())
                .put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("zoom", p.zoom.toDouble())
                .put("angle", p.angle.toDouble()).put("opacity", p.opacity.toDouble()))
        }
        return prefs.edit().putString(KEY, arr.toString()).commit()
    }

    fun image(id: String): Bitmap? = runCatching { decode(ImageDecoder.createSource(file(id))) }.getOrNull()
    private fun decode(src: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        require(w > 0 && h > 0 && max(w, h) <= 30_000)
        val scale = min(1f, 1280f / max(w, h))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
    }

    companion object {
        const val KEY = "studio_images_v1"
        const val LIMIT = 6
        private val ID = Regex("[0-9a-f-]{36}")
        private val LOCK = Any()
    }
}

internal class StudioImageRenderer(private val store: StudioImageStore) {
    private val assets = LinkedHashMap<String, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    fun draw(canvas: Canvas, viewport: RectF, layers: List<StudioImage>) {
        assets.keys.retainAll(layers.map { it.id }.toSet())
        if (layers.isEmpty()) return
        canvas.save()
        canvas.clipRect(viewport)
        for (layer in layers) {
            val bitmap = assets[layer.id] ?: store.image(layer.id)?.also { assets[layer.id] = it } ?: continue
            val box = layer.pose.layout(viewport.width(), viewport.height(), layer.aspect)
            val x = viewport.left + box.x
            val y = viewport.top + box.y
            target.set(x - box.width / 2f, y - box.height / 2f, x + box.width / 2f, y + box.height / 2f)
            paint.alpha = (layer.pose.safe().opacity * 255).roundToInt()
            canvas.save()
            canvas.rotate(box.angle, x, y)
            canvas.drawBitmap(bitmap, null, target, paint)
            canvas.restore()
        }
        canvas.restore()
    }
}
