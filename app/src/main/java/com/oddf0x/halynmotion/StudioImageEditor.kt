package com.oddf0x.halynmotion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.hypot

/** One overlay for selecting, moving, scaling and rotating independent image layers. */
internal class StudioImageEditor(
    context: Context,
    private val findAt: (Float, Float) -> StudioImage?,
    private val onSelect: (String) -> Unit,
    private val onChange: (String, ImagePose, Boolean) -> Unit
) : View(context) {
    var selection: StudioImage? = null
        set(value) { field = value; invalidate() }
    private var active: StudioImage? = null
    private var original: ImagePose? = null
    private var base: ImagePose? = null
    private var mode = 0
    private var startX = 0f
    private var startY = 0f
    private var distance = 1f
    private var angle = 0f
    private var touchId = -1
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(225, 22, 23, 29)
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private val rect = RectF()
    private fun dp(n: Float) = n * resources.displayMetrics.density
    private fun xUnit() = width.toFloat().coerceAtLeast(1f)
    private fun yUnit() = height.toFloat().coerceAtLeast(1f)
    private fun box(image: StudioImage) = image.pose.layout(xUnit(), yUnit(), image.aspect)
    private fun degrees(y: Float, x: Float) = Math.toDegrees(atan2(y, x).toDouble()).toFloat()
    private fun distance(x: Float, y: Float) = hypot(x, y).coerceAtLeast(1f)

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Image layer. Drag to move. Bottom handle resizes, top handle turns. Pinch and rotate with two fingers."
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = selection?.let(::box) ?: return
        val halfW = b.width / 2f
        val halfH = b.height / 2f
        rect.set(b.x - halfW, b.y - halfH, b.x + halfW, b.y + halfH)
        canvas.save()
        canvas.rotate(b.angle, b.x, b.y)
        canvas.drawRect(rect, shadow)
        canvas.drawRect(rect, outline)
        canvas.drawCircle(rect.right, rect.top, dp(7f), dot)
        canvas.drawCircle(rect.right, rect.bottom, dp(7f), dot)
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val current = selection
                val at = current?.takeIf {
                    val b = box(it)
                    val handles = listOf(b.handle(true), b.handle(false))
                    handles.any { h -> distance(event.x - h.first, event.y - h.second) < dp(23f) }
                } ?: findAt(event.x / xUnit(), event.y / yUnit()) ?: return false
                if (selection?.id != at.id) onSelect(at.id)
                active = at
                original = at.pose
                base = at.pose
                val b = box(at)
                val lower = b.handle(true)
                val upper = b.handle(false)
                mode = when {
                    distance(event.x - lower.first, event.y - lower.second) < dp(22f) -> 2
                    distance(event.x - upper.first, event.y - upper.second) < dp(22f) -> 3
                    else -> 1
                }
                startX = event.x
                startY = event.y
                distance = distance(startX - b.x, startY - b.y)
                angle = degrees(startY - b.y, startX - b.x)
                touchId = event.getPointerId(0)
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (active == null || event.pointerCount != 2) return true
                val selected = selection ?: active ?: return true
                base = selected.pose
                mode = 4
                val dx = event.getX(1) - event.getX(0)
                val dy = event.getY(1) - event.getY(0)
                distance = distance(dx, dy)
                angle = degrees(dy, dx)
                startX = (event.getX(0) + event.getX(1)) / 2f
                startY = (event.getY(0) + event.getY(1)) / 2f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val image = active ?: return false
                val start = base ?: return false
                val center = start.layout(xUnit(), yUnit(), image.aspect)
                val i = event.findPointerIndex(touchId).coerceAtLeast(0)
                val x = event.getX(i)
                val y = event.getY(i)
                val next = when {
                    mode == 4 && event.pointerCount >= 2 -> {
                        val dx = event.getX(1) - event.getX(0)
                        val dy = event.getY(1) - event.getY(0)
                        start.copy(
                            zoom = start.zoom * distance(dx, dy) / distance,
                            angle = start.angle + degrees(dy, dx) - angle,
                            x = start.x + ((event.getX(0) + event.getX(1)) / 2f - startX) / xUnit(),
                            y = start.y + ((event.getY(0) + event.getY(1)) / 2f - startY) / yUnit()
                        )
                    }
                    mode == 2 -> start.copy(zoom = start.zoom * distance(x - center.x, y - center.y) / distance)
                    mode == 3 -> start.copy(angle = start.angle + degrees(y - center.y, x - center.x) - angle)
                    else -> start.copy(x = start.x + (x - startX) / xUnit(),
                        y = start.y + (y - startY) / yUnit())
                }.safe()
                selection = image.copy(pose = next)
                onChange(image.id, next, false)
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == 4 && event.pointerCount == 2) {
                    val i = if (event.actionIndex == 0) 1 else 0
                    touchId = event.getPointerId(i)
                    startX = event.getX(i)
                    startY = event.getY(i)
                    base = selection?.pose ?: base
                    mode = 1
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val image = active ?: return false
                val pose = if (event.actionMasked == MotionEvent.ACTION_CANCEL) original else selection?.pose
                val changed = pose != original
                if (pose != null) onChange(image.id, pose, event.actionMasked == MotionEvent.ACTION_UP && changed)
                active = null
                base = null
                original = null
                parent.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return active != null
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
