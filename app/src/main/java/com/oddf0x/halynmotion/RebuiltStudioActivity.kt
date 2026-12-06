package com.oddf0x.halynmotion

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Independent HALYN studio front end. All artwork is authored against one device-shaped
 * canvas and uses the same composition order as the deployed live wallpaper.
 */
class RebuiltStudioActivity : Activity() {
    private val prefs by lazy { MotionPreferences(this) }
    private val photos by lazy { PhotoWallpaperStore(applicationContext) }
    private val images by lazy { StudioImageStore(applicationContext) }
    private val widgets by lazy { WallpaperWidgetStore(applicationContext) }
    private val cutouts by lazy { DepthLayerStore(applicationContext) }
    private val automaticSubject by lazy { AutoSubjectCutout(applicationContext) }
    private val gyro by lazy { GyroParallax(this) }
    private val diagnostics by lazy { getSharedPreferences(GlassDock.DIAGNOSTICS, MODE_PRIVATE) }
    private val tracker by lazy { SpatialTracker(this) }
    private var layers = emptyList<StudioImage>()
    private var currentImage: StudioImage? = null
    private var widgetDraft: List<WallpaperWidget>? = null
    private var widgetId: String? = null
    private var selection = BACKGROUND
    private var editing = true
    private var active = false
    private var importing = false
    private var replaceId: String? = null
    private var dockMode = GlassDockRenderer.Mode.OFF

    private lateinit var preview: Preview
    private lateinit var imageTools: StudioImageEditor
    private lateinit var widgetTools: WidgetGridEditor
    private lateinit var dockDrag: View
    private lateinit var rail: LinearLayout
    private lateinit var railScroll: HorizontalScrollView
    private lateinit var titleLine: TextView
    private lateinit var detailLine: TextView
    private lateinit var actions: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var previewToggle: TextView
    private lateinit var tray: LinearLayout
    private lateinit var stage: FrameLayout
    private lateinit var materialPanel: ScrollView
    private var materialOpen = false

    private val bg = Color.rgb(12, 13, 17)
    private val card = Color.rgb(25, 27, 35)
    private val line = Color.rgb(49, 52, 65)
    private val white = Color.rgb(248, 248, 253)
    private val dim = Color.rgb(175, 179, 194)
    private val accent = Color.rgb(205, 197, 255)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (::preview.isInitialized) preview.invalidate()
        if (key == GlassDock.SCOPE && selection == DOCK && ::detailLine.isInitialized) updateHeader()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (!prefs.raw.contains("preset")) prefs.setPreset(StudioScenePolicy.DEFAULT)
        layers = images.load()
        selection = savedInstanceState?.getString("selected") ?: BACKGROUND
        replaceId = savedInstanceState?.getString("replacement")
        buildScreen()
        select(selection)
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("selected", selection)
        out.putString("replacement", replaceId)
        super.onSaveInstanceState(out)
    }

    override fun onStart() {
        super.onStart()
        prefs.raw.registerOnSharedPreferenceChangeListener(listener)
        diagnostics.registerOnSharedPreferenceChangeListener(listener)
    }

    override fun onResume() {
        super.onResume()
        active = true
        syncMotion()
        if (::preview.isInitialized) {
            updateHeader()
            preview.invalidate()
        }
    }

    override fun onPause() {
        active = false
        gyro.stop()
        tracker.stop()
        super.onPause()
    }

    override fun onStop() {
        prefs.raw.unregisterOnSharedPreferenceChangeListener(listener)
        diagnostics.unregisterOnSharedPreferenceChangeListener(listener)
        super.onStop()
    }

    private fun syncMotion() {
        if (!active) return
        val state = prefs.get()
        if (state.preset == StarWindowRenderer.SCENE_INDEX) {
            gyro.stop()
            tracker.configureSky(state)
            tracker.start(state.starSensitivity)
        } else {
            tracker.stop()
            if (state.gyroMode != 0) gyro.start() else gyro.stop()
        }
    }

    private fun buildScreen() {
        val root = column().apply {
            setBackgroundColor(bg)
            setPadding(dp(18), dp(8), dp(18), dp(10))
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(dp(18) + bars.left, dp(8) + bars.top, dp(18) + bars.right, dp(10) + bars.bottom)
                insets
            }
        }
        window.setDecorFitsSystemWindows(false)
        val header = row()
        header.addView(label("HALYN", 21f, white, true).apply { letterSpacing = .10f },
            LinearLayout.LayoutParams(0, -2, 1f))
        previewToggle = chip("Preview") { togglePreview() }
        header.addView(previewToggle)
        root.addView(header, LinearLayout.LayoutParams(-1, dp(46)))

        stage = FrameLayout(this).apply { setPadding(dp(4), dp(6), dp(4), dp(6)) }
        val surface = FrameLayout(this).apply {
            background = block(17, Color.BLACK, line)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(17).toFloat())
                }
            }
        }
        preview = Preview()
        surface.addView(preview, FrameLayout.LayoutParams(-1, -1))
        imageTools = StudioImageEditor(this,
            findAt = { x, y ->
                val w = imageTools.width.coerceAtLeast(1).toFloat()
                val h = imageTools.height.coerceAtLeast(1).toFloat()
                layers.asReversed().firstOrNull { it.pose.layout(w, h, it.aspect).hit(x, y, dp(10).toFloat()) }
            },
            onSelect = { id -> select(IMAGE + id) },
            onChange = { id, pose, commit ->
                val source = layers.firstOrNull { it.id == id }
                currentImage = source?.copy(pose = pose)
                if (commit) {
                    images.update(id, pose)
                    layers = images.load()
                    currentImage = null
                }
                preview.invalidate()
            })
        surface.addView(imageTools, FrameLayout.LayoutParams(-1, -1))
        widgetTools = WidgetGridEditor(this,
            onPreview = { widgetDraft = it; preview.invalidate() },
            onCommit = { widgets.save(it); widgetDraft = null; preview.invalidate() },
            onSelection = { widgetId = it; updateHeader(); refreshActions() })
        surface.addView(widgetTools, FrameLayout.LayoutParams(-1, -1))
        dockDrag = object : View(this) {
            private var started = false
            private var grabOffset = 0f
            init { contentDescription = "Drag the dock up or down to set its placement" }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (!prefs.raw.getBoolean(GlassDock.ENABLED, false) || height < 1) return false
                val ratio = width.toFloat() / height.toFloat()
                val radius = minOf(ratio * .087f, .052f)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val gap = prefs.raw.getInt(GlassDock.GAP, GlassDock.DEFAULT_GAP) / 100f
                        grabOffset = event.y / height - (1f - gap - radius)
                        started = kotlin.math.abs(grabOffset) < .08f
                        return started
                    }
                    MotionEvent.ACTION_MOVE -> if (started) {
                        val gap = ((1f - (event.y / height - grabOffset) - radius) * 100f).roundToInt().coerceIn(2, 12)
                        prefs.raw.edit().putInt(GlassDock.GAP, gap).apply()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (started) {
                        started = false
                        performClick()
                        return true
                    }
                }
                return false
            }
            override fun performClick(): Boolean { super.performClick(); return true }
        }
        surface.addView(dockDrag, FrameLayout.LayoutParams(-1, -1))
        stage.addView(surface, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        stage.addOnLayoutChangeListener { v, l, t, r, b, a, c, d, e ->
            if (r - l == d - a && b - t == e - c) return@addOnLayoutChangeListener
            val bounds = windowManager.currentWindowMetrics.bounds
            val ratio = bounds.width().toFloat() / bounds.height().coerceAtLeast(1)
            val maxW = (v.width - v.paddingLeft - v.paddingRight).coerceAtLeast(1)
            val maxH = (v.height - v.paddingTop - v.paddingBottom).coerceAtLeast(1)
            val w = minOf(maxW, (maxH * ratio).roundToInt()).coerceAtLeast(1)
            val h = (w / ratio).roundToInt().coerceIn(1, maxH)
            val lp = surface.layoutParams
            if (lp.width != w || lp.height != h) {
                lp.width = w
                lp.height = h
                surface.layoutParams = lp
            }
        }
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        tray = column().apply { setPadding(0, dp(5), 0, 0) }
        rail = row()
        railScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(rail, FrameLayout.LayoutParams(-2, -1))
        }
        tray.addView(railScroll, LinearLayout.LayoutParams(-1, dp(46)))
        panel = column().apply {
            background = block(22, card, line)
            setPadding(dp(13), dp(8), dp(13), dp(7))
        }
        titleLine = label("", 15f, white, true)
        detailLine = label("", 12f, dim).apply { maxLines = 2 }
        panel.addView(titleLine)
        panel.addView(detailLine)
        actions = row().apply { setPadding(0, dp(3), 0, 0) }
        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions, FrameLayout.LayoutParams(-2, -2))
        }
        panel.addView(toolScroll)
        tray.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        materialPanel = ScrollView(this).apply {
            visibility = View.GONE
            background = block(19, card, line)
            isFillViewport = true
        }
        tray.addView(materialPanel, LinearLayout.LayoutParams(-1, dp(174)).apply { topMargin = dp(6) })
        root.addView(tray)
        val foot = row()
        foot.addView(chip("+ Add") { addElements() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        foot.addView(chip("Apply wallpaper", true) { applyWallpaper() },
            LinearLayout.LayoutParams(0, dp(48), 2f).apply { marginStart = dp(9) })
        root.addView(foot, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(9) })
        setContentView(root)
        root.requestApplyInsets()
    }

    private fun togglePreview() {
        editing = !editing
        previewToggle.text = if (editing) "Preview" else "Edit"
        tray.visibility = if (editing) View.VISIBLE else View.GONE
        materialPanel.visibility = if (editing && materialOpen && selection == DOCK) View.VISIBLE else View.GONE
        updateOverlays()
        preview.invalidate()
    }

    private fun select(key: String) {
        selection = if (key.startsWith(IMAGE) && layers.none { IMAGE + it.id == key }) BACKGROUND else key
        if (selection != DOCK) materialOpen = false
        materialPanel.visibility = if (editing && materialOpen && selection == DOCK) View.VISIBLE else View.GONE
        updateRail()
        updateHeader()
        refreshActions()
        updateOverlays()
        preview.invalidate()
    }

    private fun updateRail() {
        val previousX = railScroll.scrollX
        rail.removeAllViews()
        val list = mutableListOf(BACKGROUND to "Background")
        list.addAll(layers.mapIndexed { i, img -> IMAGE + img.id to "Image ${i + 1}" })
        if (prefs.get().preset == PhotoWallpaperStore.SCENE_INDEX) list.add(CUTOUT to "Cutout")
        list.add(WIDGETS to "Clock & widgets")
        list.add(DOCK to "Dock")
        var chosen: View? = null
        list.forEach { (key, name) ->
            val item = chip(name, key == selection) { select(key) }
            if (key == selection) { chosen = item; item.isSelected = true }
            rail.addView(item, LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(7) })
        }
        railScroll.post {
            val item = chosen ?: return@post
            when {
                item.left < previousX -> railScroll.smoothScrollTo(item.left, 0)
                item.right > previousX + railScroll.width -> railScroll.smoothScrollTo(item.right - railScroll.width, 0)
                else -> railScroll.scrollTo(previousX, 0)
            }
        }
    }

    private fun updateOverlays() {
        val selectedImage = layers.firstOrNull { IMAGE + it.id == selection }
        imageTools.selection = selectedImage
        imageTools.visibility = if (editing && selection != WIDGETS && selection != DOCK) View.VISIBLE else View.GONE
        if (editing && selection == WIDGETS) {
            if (!widgets.active()) widgets.activate(prefs.get())
            widgetTools.replace(widgets.load(), widgetId)
            widgetTools.visibility = View.VISIBLE
        } else widgetTools.visibility = View.GONE
        dockDrag.visibility = if (editing && selection == DOCK) View.VISIBLE else View.GONE
    }

    private fun updateHeader() {
        val name = when (selection) {
            BACKGROUND -> "Background"
            CUTOUT -> "Photo cutout"
            WIDGETS -> widgets.load().firstOrNull { it.id == widgetId }
                ?.let { WallpaperWidget.LABELS[it.kind] } ?: "Clock & widgets"
            DOCK -> "Glass dock"
            else -> "Image layer"
        }
        titleLine.text = name
        detailLine.text = when (selection) {
            BACKGROUND -> if (importing) "Importing…" else "Choose a photo or a live background."
            CUTOUT -> if (cutouts.available()) "Subject can sit in front of the clock." else "Lift the subject out of the background."
            WIDGETS -> "Tap to select. Drag to move; pinch to resize."
            DOCK -> when (dockMode) {
                GlassDockRenderer.Mode.REFRACTION -> when (diagnostics.getInt(GlassDock.SCOPE, -1)) {
                    WallpaperManager.FLAG_SYSTEM -> "Live glass · Home only. Drag to position."
                    (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK) -> "Home and Lock share wallpaper; dock is hidden."
                    else -> "Live glass preview · Drag to position."
                }
                GlassDockRenderer.Mode.TINT -> "Tint fallback · This preview cannot sample live glass."
                else -> "Behind your icons on Home, never on Lock."
            }
            else -> "Drag to move. Pinch or twist to transform."
        }
    }

    private fun refreshActions() {
        actions.removeAllViews()
        fun act(text: String, f: () -> Unit) {
            actions.addView(chip(text, action = f), LinearLayout.LayoutParams(-2, dp(38)).apply { marginEnd = dp(7) })
        }
        when (selection) {
            BACKGROUND -> {
                act("Gallery") { choose(PHOTO) }
                act("Live scenes") { scenes() }
                if (prefs.get().preset == PhotoWallpaperStore.SCENE_INDEX) act("Fit / fill") { framing() }
                else act("Motion") { motion() }
            }
            CUTOUT -> {
                act("Auto cutout") { autoCutout() }
                act("Trace") {
                    DepthMaskEditor(this) { prefs.setDepthEnabled(true); updateHeader(); preview.invalidate() }.show()
                }
                if (cutouts.available()) act(if (prefs.get().depthEnabled) "Hide" else "Show") {
                    prefs.setDepthEnabled(!prefs.get().depthEnabled); refreshActions(); preview.invalidate()
                }
            }
            DOCK -> {
                act(if (prefs.raw.getBoolean(GlassDock.ENABLED, false)) "Turn off" else "Turn on") {
                    prefs.raw.edit().putBoolean(GlassDock.ENABLED, !prefs.raw.getBoolean(GlassDock.ENABLED, false)).apply()
                    refreshActions(); preview.invalidate()
                }
                act(if (materialOpen) "Done" else "Material") {
                    materialOpen = !materialOpen
                    if (materialOpen) dockSheet() else materialPanel.visibility = View.GONE
                    refreshActions()
                }
            }
            WIDGETS -> {
                act("+ Widget") { addWidget() }
                act("Clock style") { clockStyles() }
                act("Clock font") { clockFonts() }
                if (widgetId != null) act("Widget options") { widgetOptions() }
            }
            else -> {
                val img = layers.firstOrNull { IMAGE + it.id == selection } ?: return
                act("↻ Replace") { replaceId = img.id; choose(FOREGROUND) }
                act("Layer options") { imageOptions(img) }
            }
        }
    }

    private fun addElements() {
        AlertDialog.Builder(this).setTitle("Add a layer")
            .setItems(arrayOf("Image from Gallery", "Image from files", "Clock or widget", "Photo cutout", "Glass dock")) { _, i ->
                when (i) {
                    0, 1 -> { replaceId = null; choose(FOREGROUND, i == 1) }
                    2 -> addWidget()
                    3 -> if (prefs.get().preset == PhotoWallpaperStore.SCENE_INDEX && photos.available()) select(CUTOUT)
                         else toast("Choose a background photo first.")
                    4 -> { prefs.raw.edit().putBoolean(GlassDock.ENABLED, true).apply(); select(DOCK) }
                }
            }.show()
    }

    private fun scenes() {
        val names = StudioScenePolicy.names
        AlertDialog.Builder(this).setTitle("Background scene").setItems(names) { _, i ->
            when (i) {
                0 -> if (photos.available()) prefs.setPreset(PhotoWallpaperStore.SCENE_INDEX) else choose(PHOTO)
                else -> prefs.setPreset(StudioScenePolicy.idAt(i))
            }
            syncMotion()
            select(BACKGROUND)
        }.setNegativeButton("Browse files") { _, _ -> choose(PHOTO, true) }.show()
    }

    private fun framing() {
        val state = prefs.get()
        AlertDialog.Builder(this).setTitle("Frame background")
            .setSingleChoiceItems(arrayOf("Fit full photo", "Fill screen", "Auto"), state.photoFitMode) { dialog, i ->
                prefs.setPhotoFitMode(i); dialog.dismiss(); preview.invalidate()
            }.show()
    }

    private fun motion() {
        val body = column()
        slider(body, "Animation speed", 25, 200, (prefs.get().speed * 100).roundToInt()) {
            prefs.setSpeed(it / 100f)
        }
        slider(body, "Tilt motion (0 = off)", 0, 3, prefs.get().gyroMode) {
            prefs.setGyroMode(it); syncMotion()
        }
        showControls("Motion", body)
    }

    private fun autoCutout() {
        if (!photos.available()) { toast("Choose a photo first."); return }
        detailLine.text = "Finding the subject…"
        automaticSubject.start(onProgress = {
            if (!isDestroyed && selection == CUTOUT) detailLine.text = it
        }, onComplete = { ok, message ->
            if (!isDestroyed) {
                if (ok) prefs.setDepthEnabled(true)
                if (selection == CUTOUT) { updateHeader(); refreshActions() }
                preview.invalidate()
                toast(message)
            }
        })
    }

    private fun addWidget() {
        val kinds = WallpaperWidget.KINDS
        AlertDialog.Builder(this).setTitle("Add a widget")
            .setItems(kinds.map { WallpaperWidget.LABELS[it] ?: it }.toTypedArray()) { _, i ->
                if (!widgets.active()) widgets.activate(prefs.get())
                if (kinds[i] == "clock" && prefs.get().clockStyle == 0) prefs.setClockStyle(1)
                val added = widgets.add(kinds[i])
                if (added != null) { widgetId = added.id; select(WIDGETS) }
                else toast("Couldn’t add another widget.")
            }.show()
    }

    private fun clockStyles() {
        val faces = arrayOf("Off", "Minimal", "Editorial", "Digital", "Thin", "Bold", "Stacked")
        AlertDialog.Builder(this).setTitle("Clock style")
            .setSingleChoiceItems(faces, prefs.get().clockStyle) { dialog, value ->
                prefs.setClockStyle(value)
                if (value != 0 && widgets.load().none { it.kind == "clock" }) {
                    if (!widgets.active()) widgets.activate(prefs.get())
                    if (widgets.load().none { it.kind == "clock" }) widgetId = widgets.add("clock")?.id
                }
                dialog.dismiss()
                select(WIDGETS)
            }.show()
    }

    private fun clockFonts() {
        val imports = ClockFontStore.list(this)
        val options = ClockFontStore.names + imports.map { it.name } + listOf("Import font file")
        AlertDialog.Builder(this).setTitle("Clock font").setItems(options.toTypedArray()) { _, i ->
            when {
                i < ClockFontStore.names.size -> prefs.setClockFont(i)
                i < options.lastIndex -> prefs.selectImportedClockFont(imports[i - ClockFontStore.names.size].id)
                else -> try {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                        .addCategory(Intent.CATEGORY_OPENABLE), FONT)
                } catch (_: android.content.ActivityNotFoundException) { toast("No file picker available.") }
            }
            preview.invalidate()
        }.show()
    }

    private fun widgetOptions() {
        val item = widgets.load().find { it.id == widgetId } ?: return
        val names = if (item.kind == "text") arrayOf("Colour", "Edit text", "Remove")
                    else arrayOf("Colour", "Remove")
        AlertDialog.Builder(this).setTitle(WallpaperWidget.LABELS[item.kind] ?: "Widget")
            .setItems(names) { _, i ->
                when (names[i]) {
                    "Colour" -> ColorPickerDialog(this, item.color) {
                        widgets.update(item.id) { old -> old.copy(color = it) }
                        select(WIDGETS)
                    }.show()
                    "Edit text" -> {
                        val input = EditText(this).apply { setText(item.label); setSingleLine() }
                        AlertDialog.Builder(this).setTitle("Widget text").setView(input)
                            .setPositiveButton("Save") { _, _ ->
                                widgets.update(item.id) { old -> old.copy(label = input.text.toString().take(48)) }
                                select(WIDGETS)
                            }.setNegativeButton("Cancel", null).show()
                    }
                    else -> { widgets.delete(item.id); widgetId = null; select(WIDGETS) }
                }
            }.show()
    }

    private fun imageOptions(image: StudioImage) {
        val body = column()
        slider(body, "Opacity", 0, 100, (image.pose.opacity * 100).roundToInt()) { opacity ->
            val current = layers.firstOrNull { it.id == image.id } ?: return@slider
            images.update(image.id, current.pose.copy(opacity = opacity / 100f))
            layers = images.load(); preview.invalidate()
        }
        val options = row()
        options.addView(chip("Forward") { images.reorder(image.id, true); layers = images.load(); select(selection) })
        options.addView(chip("Backward") { images.reorder(image.id, false); layers = images.load(); select(selection) },
            LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        body.addView(options)
        AlertDialog.Builder(this).setTitle("Image layer").setView(body)
            .setPositiveButton("Done", null).setNeutralButton("Remove image") { _, _ ->
                images.remove(image.id); layers = images.load(); select(BACKGROUND)
            }.show()
    }

    private fun dockSheet() {
        val body = column()
        val material = prefs.raw
        fun materialSlider(label: String, key: String, from: Int, to: Int, def: Int) {
            slider(body, label, from, to, material.getInt(key, def)) {
                material.edit().putInt(key, it).apply()
                preview.invalidate()
            }
        }
        val rail = row()
        fun preset(name: String, tint: Int, amount: Int, gloss: Int, frost: Int) {
            rail.addView(chip(name) {
                material.edit().putBoolean(GlassDock.ENABLED, true)
                    .putInt(GlassDock.TINT, tint).putInt(GlassDock.TINT_AMOUNT, amount)
                    .putInt(GlassDock.GLOSS, gloss).putInt(GlassDock.FROST, frost).apply()
                dockSheet(); preview.invalidate()
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        }
        preset("Clear", GlassDock.DEFAULT_TINT, 9, 70, 0)
        preset("Smoked", Color.rgb(35, 39, 58), 38, 65, 20)
        preset("Frosted", Color.rgb(218, 225, 250), 30, 35, 83)
        body.addView(rail)
        body.addView(chip("Choose tint colour") {
            ColorPickerDialog(this, material.getInt(GlassDock.TINT, GlassDock.DEFAULT_TINT)) { colour ->
                material.edit().putInt(GlassDock.TINT, colour).apply(); preview.invalidate()
            }.show()
        })
        materialSlider("Tint intensity", GlassDock.TINT_AMOUNT, 0, 100, GlassDock.DEFAULT_TINT_AMOUNT)
        materialSlider("Gloss", GlassDock.GLOSS, 0, 100, GlassDock.DEFAULT_GLOSS)
        materialSlider("Frost", GlassDock.FROST, 0, 100, GlassDock.DEFAULT_FROST)
        materialSlider("Refraction", GlassDock.LENS, 10, 100, 60)
        materialSlider("Width", GlassDock.WIDTH, 60, 94, 86)
        materialSlider("Bottom gap", GlassDock.GAP, 2, 12, GlassDock.DEFAULT_GAP)
        body.setPadding(dp(9), dp(7), dp(9), dp(10))
        materialPanel.removeAllViews()
        materialPanel.addView(body)
        materialPanel.visibility = View.VISIBLE
    }

    private fun choose(request: Int, browseFiles: Boolean = false) {
        if (importing) return
        if (!browseFiles && Build.VERSION.SDK_INT >= 33) {
            try {
                startActivityForResult(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), request)
                return
            } catch (_: android.content.ActivityNotFoundException) { }
        }
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE), request)
        } catch (_: android.content.ActivityNotFoundException) { toast("No image picker available.") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FONT) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) Thread {
                val id = runCatching { ClockFontStore.install(this, uri) }.getOrNull()
                runOnUiThread {
                    if (!isDestroyed) {
                        if (id != null) { prefs.selectImportedClockFont(id); preview.invalidate() }
                        else toast("Couldn’t open that font. Choose a TTF or OTF file.")
                    }
                }
            }.start()
            return
        }
        if (requestCode !in listOf(PHOTO, FOREGROUND)) return
        if (resultCode != RESULT_OK) { if (requestCode == FOREGROUND) replaceId = null; return }
        val uri: Uri = data?.data ?: return
        val replacement = if (requestCode == FOREGROUND) replaceId else null
        replaceId = null
        importing = true
        updateHeader()
        Thread {
            val layer = if (requestCode == FOREGROUND) runCatching { images.install(uri, replacement) }.getOrNull() else null
            val imported = requestCode == PHOTO && photos.install(uri)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                importing = false
                if (imported) {
                    prefs.photoImported()
                    prefs.setDepthEnabled(false)
                    syncMotion()
                    select(BACKGROUND)
                } else if (layer != null) {
                    layers = images.load()
                    select(IMAGE + layer.id)
                } else {
                    updateHeader()
                    toast(if (requestCode == FOREGROUND && replacement == null && layers.size >= StudioImageStore.LIMIT)
                        "You can add up to six image layers." else "Couldn’t open that image. Try another JPG, PNG or WebP.")
                }
            }
        }.start()
    }

    private fun applyWallpaper() {
        if (importing) { toast("Wait for the image to finish importing."); return }
        if (prefs.get().preset == PhotoWallpaperStore.SCENE_INDEX && !photos.available()) {
            select(BACKGROUND); choose(PHOTO); return
        }
        val manager = WallpaperManager.getInstance(this)
        if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) {
            toast("This device does not currently allow wallpaper changes.")
            return
        }
        if (prefs.raw.getBoolean(GlassDock.ENABLED, false)) toast("Choose Home screen only to show the dock.")
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, HalynWallpaperService::class.java)))
        } catch (_: android.content.ActivityNotFoundException) {
            toast("This device has no live wallpaper picker.")
        }
    }

    private fun showControls(title: String, content: LinearLayout): AlertDialog {
        content.setPadding(dp(20), dp(2), dp(20), dp(10))
        return AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("Done", null).show()
    }

    private fun slider(root: LinearLayout, title: String, min: Int, max: Int, value: Int, set: (Int) -> Unit) {
        val current = value.coerceIn(min, max)
        val caption = label("$title  ·  $current", 13f, white)
        root.addView(caption, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        root.addView(SeekBar(this).apply {
            this.max = max
            this.min = min
            progress = current
            contentDescription = title
            stateDescription = current.toString()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    caption.text = "$title  ·  $progress"
                    bar?.stateDescription = progress.toString()
                    if (fromUser) set(progress)
                }
            })
        }, LinearLayout.LayoutParams(-1, dp(42)))
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun block(radius: Int, color: Int, outline: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
        if (outline != null) setStroke(dp(1), outline)
    }
    private fun label(value: String, size: Float, color: Int, strong: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (strong) setTypeface(typeface, Typeface.BOLD)
        }
    private fun chip(value: String, primary: Boolean = false, action: () -> Unit) =
        label(value, 13f, if (primary) bg else white, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(4))
            minimumHeight = dp(38)
            background = block(16, if (primary) accent else card, if (primary) null else line)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private inner class Preview : View(this@RebuiltStudioActivity) {
        private val renderer = HalynRenderer(this@RebuiltStudioActivity)
        private val widgetRenderer = WallpaperWidgetRenderer(this@RebuiltStudioActivity)
        private val clock = ClockOverlayRenderer(this@RebuiltStudioActivity)
        private val imageRenderer = StudioImageRenderer(images)
        private val dockRenderer = GlassDockRenderer()
        private val bounds = RectF()
        private val start = SystemClock.uptimeMillis()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width < 2 || height < 2) return
            val state = prefs.get()
            val star = state.preset == StarWindowRenderer.SCENE_INDEX
            val tilt = if (star) ParallaxPose() else gyro.pose(state)
            bounds.set(0f, 0f, width.toFloat(), height.toFloat())
            val raw = prefs.raw
            val mode = dockRenderer.draw(canvas, bounds.takeIf { raw.getBoolean(GlassDock.ENABLED, false) },
                raw.getInt(GlassDock.WIDTH, 86), raw.getInt(GlassDock.GAP, GlassDock.DEFAULT_GAP),
                raw.getInt(GlassDock.LENS, 60), GlassDock.readMaterial(raw)) { target ->
                renderer.draw(target, state, (SystemClock.uptimeMillis() - start) / 1000f,
                    starPose = if (star) tracker.pose() else null, gyro = tilt)
                if (widgetRenderer.active()) widgetRenderer.draw(target, state, overrideItems = widgetDraft)
                else clock.draw(target, state)
                renderer.drawForeground(target, state, tilt)
                val draft = currentImage
                imageRenderer.draw(target, bounds, if (draft == null) layers
                    else layers.map { if (it.id == draft.id) draft else it })
            }
            if (mode != dockMode) {
                dockMode = mode
                if (selection == DOCK) post { updateHeader() }
            }
            if (!active) return
            if (state.preset != PhotoWallpaperStore.SCENE_INDEX || state.gyroMode != 0)
                postInvalidateDelayed(1000L / state.fps.coerceAtLeast(1))
            else widgetRenderer.refreshIntervalMillis(state.clockStyle)?.let {
                postInvalidateDelayed(StaticWallpaperRefresh.delayMillis(System.currentTimeMillis(), it))
            }
        }
    }

    companion object {
        private const val BACKGROUND = "background"
        private const val CUTOUT = "cutout"
        private const val WIDGETS = "widgets"
        private const val DOCK = "dock"
        private const val IMAGE = "image:"
        private const val PHOTO = 9101
        private const val FOREGROUND = 9102
        private const val FONT = 9103
    }
}
