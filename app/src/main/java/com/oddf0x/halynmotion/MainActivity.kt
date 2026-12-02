package com.oddf0x.halynmotion

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.provider.MediaStore
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

/**
 * HALYN Motion — a focused wallpaper studio.
 *
 * Editorial typography, a generous live preview, understated scene selection,
 * one-touch palettes and a full HSV/HEX editor. All controls use standard
 * accessible Android views. Preserves all 28 original shaders alongside 30 new ones.
 */
class MainActivity : Activity() {
    private val prefs by lazy { MotionPreferences(this) }
    private val savedPalettes by lazy { SavedPalettes(this) }
    private val previewTracker by lazy { SpatialTracker(this) }
    private val previewGyro by lazy { GyroParallax(this) }
    private val previewSignals by lazy { SceneSignalSampler(this, prefs.raw) }
    private val skyLocation by lazy {
        SkyLocationController(this, prefs,
            onStatus = { message -> if (::skyStatus.isInitialized) skyStatus.text = message },
            onSaved = {
                refreshSkyUi()
                syncStarTracking()
                if (::preview.isInitialized) preview.invalidate()
            })
    }
    private lateinit var preview: LivePreview
    private lateinit var editorScroll: ScrollView
    private lateinit var layerStrip: LinearLayout
    private lateinit var quickStrip: LinearLayout
    private lateinit var quickActions: LinearLayout
    private lateinit var quickStatus: TextView
    private lateinit var inspector: LinearLayout
    private lateinit var inspectorHeading: TextView
    private lateinit var inspectorContents: LinearLayout
    private lateinit var previewButton: TextView
    private var inspectorOpen = false
    private var inspectorAdvanced = false
    private var previewOnly = false
    private var advancedPanel: LinearLayout? = null
    private var dockToggle: Switch? = null
    private lateinit var layerRail: LinearLayout
    private lateinit var imageLayerControls: LinearLayout
    private lateinit var imageEditor: StudioImageEditor
    private lateinit var dockDrawStatus: TextView
    private val imageStore by lazy { StudioImageStore(this) }
    private var images: List<StudioImage> = emptyList()
    private var inFlightImage: StudioImage? = null
    private var selectedLayer = "background"
    private var imageImportPending = false
    private var imageReplaceId: String? = null
    private var previewDockMode = GlassDockRenderer.Mode.OFF
    private lateinit var editorPanels: List<LinearLayout>
    private lateinit var dockStatus: TextView
    private lateinit var photoSettings: LinearLayout
    private lateinit var photoButton: TextView
    private lateinit var importButton: TextView
    private var importingPhoto = false
    private var galleryLoaded = false
    private val lastDockScope by lazy { getSharedPreferences(GlassDock.DIAGNOSTICS, MODE_PRIVATE) }
    private val widgetStore by lazy { WallpaperWidgetStore(this) }
    private lateinit var widgetGrid: WidgetGridEditor
    private lateinit var widgetControls: LinearLayout
    private lateinit var widgetEditButton: TextView
    private var editingWidgets = false
    private var selectedWidgetId: String? = null
    private var stagedWidgets: List<WallpaperWidget>? = null
    private lateinit var onlineGallery: CommonsGalleryView
    private lateinit var onlineCredit: TextView
    private lateinit var maskStatus: TextView
    private lateinit var depthToggle: Switch
    private val autoSubject by lazy { AutoSubjectCutout(applicationContext) }
    private lateinit var photoFitChoices: LinearLayout
    private lateinit var clockStyles: LinearLayout
    private lateinit var clockPositions: LinearLayout
    private lateinit var clockFonts: LinearLayout
    private lateinit var fontLibraryButton: TextView
    private lateinit var clockPlacementToggle: Switch
    private var awaitingClockOverlayPermission = false
    private var awaitingWidgetOverlayPermission = false
    private val originalCards = mutableListOf<Pair<Int, LinearLayout>>()
    private val originalTileRenderer by lazy { HalynRenderer(this) }
    private lateinit var effectPanel: LinearLayout
    private lateinit var auraCyberControls: LinearLayout
    private lateinit var gyroModes: LinearLayout
    private lateinit var gyroPanel: LinearLayout
    private lateinit var mountainDepthPanel: LinearLayout
    private lateinit var clockOptionsPanel: LinearLayout
    private lateinit var starControls: LinearLayout
    private lateinit var densityChoices: LinearLayout
    private lateinit var effectsChoices: LinearLayout
    private lateinit var skyStatus: TextView
    private lateinit var skyToggle: TextView
    private lateinit var palettes: LinearLayout
    private lateinit var fourColorSwatches: LinearLayout
    private lateinit var fourColorToggle: Switch
    private lateinit var frameRates: LinearLayout
    private lateinit var qualityModes: LinearLayout
    private lateinit var activeSceneName: TextView
    private lateinit var activeMechanicDescription: TextView
    private lateinit var activeColourName: TextView

    private val backgroundColor = Color.rgb(10, 11, 14)
    private val cardColor = Color.rgb(22, 23, 28)
    private val borderColor = Color.rgb(47, 48, 55)
    private val ink = Color.rgb(248, 248, 250)
    private val secondary = Color.rgb(157, 158, 167)
    private val subtle = Color.rgb(112, 113, 122)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        imageReplaceId = savedInstanceState?.getString("imageReplaceId")
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = 0

        val frame = FrameLayout(this).apply {
            setBackgroundColor(backgroundColor)
        }
        frame.setOnApplyWindowInsetsListener { view, insets ->
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        val column = vertical().apply { setPadding(dp(14), 0, dp(14), dp(5)) }
        frame.addView(column, FrameLayout.LayoutParams(-1, -1))
        buildHeader(column)
        buildPreview(column)
        buildLayers(column)
        buildQuickControls(column)
        buildInspector(column)
        buildDepthStudio(editorPanels[0], editorPanels[4])
        buildGlassDock(editorPanels[1])
        buildWidgetStudio(editorPanels[2])
        buildClock(editorPanels[3])
        images = imageStore.load()
        selectLayer(savedInstanceState?.getString("studioLayer") ?: "background")
        buildApplyBar(column)

        setContentView(frame)
        refreshScene()
        refreshClockStyles()
        refreshClockPositions()
        refreshClockFonts()
        syncMotionTracking()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("studioLayer", selectedLayer)
        outState.putString("imageReplaceId", imageReplaceId)
        super.onSaveInstanceState(outState)
    }

    private fun vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun buildHeader(root: LinearLayout) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("HALYN", 22f, ink, Typeface.BOLD).apply { letterSpacing = .05f },
            LinearLayout.LayoutParams(0, -2, 1f))
        previewButton = studioButton("Preview") { showPreviewOnly(!previewOnly) }
        header.addView(previewButton)
        header.addView(studioButton("⋯", "More editor settings") { showAdvancedInspector() },
            LinearLayout.LayoutParams(-2, dp(46)).apply { marginStart = dp(6) })
        root.addView(header, LinearLayout.LayoutParams(-1, dp(52)))
    }

    private fun buildLayers(root: LinearLayout) {
        layerStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        layerRail = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        layerStrip.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            contentDescription = "Wallpaper layers. Swipe to see all layers."
            addView(layerRail)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        layerStrip.addView(studioButton("+", "Add a wallpaper layer") { showAddLayer() },
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(6) })
        root.addView(layerStrip, LinearLayout.LayoutParams(-1, dp(50)))
    }

    private fun showAddLayer() {
        AlertDialog.Builder(this).setTitle("Add a layer")
            .setItems(arrayOf("Image from Gallery", "Image from files", "Widget", "Photo cutout", "Glass dock")) { _, item ->
                when (item) {
                    0 -> chooseStudioImage(null)
                    1 -> chooseStudioImage(null, browseFiles = true)
                    2 -> showWidgetChoices()
                    3 -> { selectLayer("cutout"); openInspector() }
                    4 -> { selectLayer("dock"); openInspector() }
                }
            }.show()
    }

    private fun buildQuickControls(root: LinearLayout) {
        quickStrip = vertical()
        quickStatus = text("", 12f, secondary).apply { setPadding(dp(2), dp(5), dp(2), dp(1)) }
        quickStrip.addView(quickStatus)
        quickActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quickStrip.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(quickActions)
        }, LinearLayout.LayoutParams(-1, dp(49)))
        root.addView(quickStrip)
    }

    private fun refreshQuickControls() {
        if (!::quickActions.isInitialized) return
        quickActions.removeAllViews()
        fun quick(label: String, description: String = label, action: () -> Unit) {
            quickActions.addView(studioButton(label, description, action),
                LinearLayout.LayoutParams(-2, dp(46)).apply { marginEnd = dp(6) })
        }
        val current = images.firstOrNull { it.id == selectedLayer }
        quickStatus.text = when (selectedLayer) {
            "background" -> if (importingPhoto) "Importing photo…" else activeSceneName.text
            "dock" -> when (previewDockMode) {
                GlassDockRenderer.Mode.OFF -> "Dock · Off"
                GlassDockRenderer.Mode.REFRACTION -> "Dock · Live refraction"
                GlassDockRenderer.Mode.TINT -> "Dock · Basic tint"
            }
            "widgets" -> if (editingWidgets) "Drag a widget to place it." else "Widgets on the wallpaper"
            "clock" -> "Clock appearance"
            "cutout" -> "Cutout stays aligned with the photo."
            else -> "Drag to move. Pinch to resize or rotate."
        }
        when (selectedLayer) {
            "background" -> {
                quick("Gallery", "Choose a background photo") { if (!importingPhoto) chooseWallpaperPhoto() }
                quick("Adjust", "Background framing and wallpaper sources") { openInspector() }
            }
            "dock" -> {
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    val on = prefs.raw.getBoolean(GlassDock.ENABLED, false)
                    quick(if (on) "Hide dock" else "Show dock") {
                        val toggle = dockToggle
                        if (toggle != null) toggle.isChecked = !on
                    }
                }
                quick("Materials", "Dock material and placement controls") { openInspector() }
            }
            "widgets" -> {
                quick("+ Widget", "Add wallpaper widget") { showWidgetChoices() }
                quick(if (editingWidgets) "Done" else "Place") { toggleWidgetEditor() }
                quick("Adjust", "Selected widget settings") { openInspector() }
            }
            "clock" -> quick("Clock styles", "Clock face and time settings") { openInspector() }
            "cutout" -> {
                quick("Auto cutout") { openInspector(); startAutomaticMask() }
                quick("Adjust", "Cutout, trace and depth controls") { openInspector() }
            }
            else -> if (current != null) {
                quick("↻", "Reselect image from Gallery") { chooseStudioImage(current.id) }
                quick("Adjust", "Image opacity, ordering and reset") { openInspector() }
            }
        }
    }

    private fun buildInspector(root: LinearLayout) {
        inspector = vertical().apply {
            background = rounded(cardColor, 21, borderColor)
            setPadding(dp(13), 0, dp(13), dp(7))
            visibility = View.GONE
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        inspectorHeading = text("", 16f, ink, Typeface.BOLD)
        row.addView(inspectorHeading, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(studioButton("Done", "Close layer controls") { closeInspector() })
        inspector.addView(row, LinearLayout.LayoutParams(-1, dp(49)))
        inspectorContents = vertical()
        editorScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            isFillViewport = false
            addView(inspectorContents)
        }
        val inspectorHeight = minOf(dp(340), (resources.displayMetrics.heightPixels * .35f).roundToInt())
        inspector.addView(editorScroll, LinearLayout.LayoutParams(-1, inspectorHeight.coerceAtLeast(dp(90))))
        editorPanels = List(5) { vertical().also { panel -> inspectorContents.addView(panel) } }
        imageLayerControls = vertical()
        inspectorContents.addView(imageLayerControls)
        root.addView(inspector, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    private fun inspectorTitle(): String = when (selectedLayer) {
        "background" -> "Background"
        "dock" -> "Dock"
        "widgets" -> "Widgets"
        "clock" -> "Clock"
        "cutout" -> "Photo cutout"
        else -> "Image layer"
    }

    private fun openInspector() {
        inspectorAdvanced = false
        inspectorOpen = true
        syncInspector()
        editorScroll.scrollTo(0, 0)
    }

    private fun closeInspector() {
        inspectorOpen = false
        inspectorAdvanced = false
        syncInspector()
    }

    private fun syncInspector() {
        if (!::inspector.isInitialized) return
        inspector.visibility = if (inspectorOpen && !previewOnly) View.VISIBLE else View.GONE
        inspectorHeading.text = if (inspectorAdvanced) "Editor settings" else inspectorTitle()
        val names = listOf("background", "dock", "widgets", "clock", "cutout")
        editorPanels.forEachIndexed { index, panel ->
            panel.visibility = if (!inspectorAdvanced && names[index] == selectedLayer) View.VISIBLE else View.GONE
        }
        imageLayerControls.visibility = if (!inspectorAdvanced && selectedLayer !in names) View.VISIBLE else View.GONE
        advancedPanel?.visibility = if (inspectorAdvanced) View.VISIBLE else View.GONE
    }

    private fun showPreviewOnly(on: Boolean) {
        previewOnly = on
        previewButton.text = if (on) "Edit" else "Preview"
        previewButton.contentDescription = if (on) "Return to editing" else "Preview without editing guides"
        layerStrip.visibility = if (on) View.GONE else View.VISIBLE
        quickStrip.visibility = if (on) View.GONE else View.VISIBLE
        widgetGrid.visibility = if (!on && editingWidgets) View.VISIBLE else View.GONE
        imageEditor.visibility = if (!on && selectedLayer != "widgets") View.VISIBLE else View.GONE
        syncInspector()
        preview.invalidate()
    }

    @Deprecated("Retain standard back behaviour outside the editor.")
    override fun onBackPressed() {
        when {
            previewOnly -> showPreviewOnly(false)
            inspectorOpen -> closeInspector()
            editingWidgets -> toggleWidgetEditor()
            else -> super.onBackPressed()
        }
    }

    private fun showAdvancedInspector() {
        if (previewOnly) showPreviewOnly(false)
        if (advancedPanel == null) {
            val panel = vertical()
            advancedPanel = panel
            inspectorContents.addView(panel)
            val motion = disclosure(panel, "Motion and performance")
            buildMotion(motion)
            buildBehavior(motion)
            refreshGyroModes()
            refreshFps()
            val colors = disclosure(panel, "Wallpaper colours")
            buildColours(colors)
            refreshPalette()
            val gestures = disclosure(panel, "Record fluid gestures")
            buildFluidGestures(gestures)
            buildStarWindow(panel)
            refreshStarDensity()
            refreshStarEffects()
            refreshSkyUi()
            refreshScene()
        }
        inspectorAdvanced = true
        inspectorOpen = true
        syncInspector()
        editorScroll.scrollTo(0, 0)
    }

    private fun studioButton(label: String, description: String = label, action: () -> Unit): TextView =
        text(label, 13f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(13), dp(4), dp(13), dp(4))
            background = rounded(cardColor, 14, borderColor)
            contentDescription = description
            isFocusable = true
            isClickable = true
            setOnClickListener { action() }
        }

    private fun refreshLayerRail() {
        layerRail.removeAllViews()
        val layers = listOf("background" to "Background", "dock" to "Dock") +
            images.mapIndexed { index, item -> item.id to "Image ${index + 1}" } +
            listOf("cutout" to "Photo cutout", "widgets" to "Widgets", "clock" to "Clock")
        var picked: View? = null
        for ((id, title) in layers) {
            val current = id == selectedLayer
            val tab = studioButton(title) { selectLayer(id) }.apply {
                isSelected = current
                if (current) {
                    background = rounded(ink, 14)
                    setTextColor(backgroundColor)
                }
            }
            layerRail.addView(tab, LinearLayout.LayoutParams(-2, dp(48)).apply { marginEnd = dp(6) })
            if (current) picked = tab
        }
        picked?.let { chip ->
            layerRail.post { (layerRail.parent as? HorizontalScrollView)?.smoothScrollTo(chip.left, 0) }
        }
    }

    private fun selectLayer(requested: String) {
        val names = listOf("background", "dock", "widgets", "clock", "cutout")
        val image = images.firstOrNull { it.id == requested }
        val next = if (image != null || requested in names) requested else "background"
        if (next != "widgets" && editingWidgets) toggleWidgetEditor()
        if (next != selectedLayer) inFlightImage = null
        selectedLayer = next
        if (next != "widgets" && !previewOnly) widgetGrid.visibility = View.GONE
        imageEditor.visibility = if (previewOnly || next == "widgets") View.GONE else View.VISIBLE
        inspectorAdvanced = false
        syncInspector()
        imageEditor.selection = image
        if (image != null) buildImageControls(image)
        if (next == "dock") refreshDockStatus()
        refreshLayerRail()
        refreshQuickControls()
        preview.invalidate()
    }

    private fun setImagePose(id: String, pose: ImagePose, commit: Boolean) {
        val image = images.firstOrNull { it.id == id } ?: return
        val updated = image.copy(pose = pose.safe())
        inFlightImage = updated
        imageEditor.selection = updated
        if (commit) {
            imageStore.update(id, updated.pose)
            images = imageStore.load()
            inFlightImage = null
        }
        preview.invalidate()
    }

    private fun buildImageControls(image: StudioImage) {
        imageLayerControls.removeAllViews()
        imageLayerControls.addView(section("Image layer", "Drag on the canvas. Pinch or use the corner handles to resize and turn."))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(label: String, description: String = label, action: () -> Unit) {
            row.addView(studioButton(label, description, action), LinearLayout.LayoutParams(-2, dp(48)).apply {
                marginEnd = dp(6)
            })
        }
        button("↻", "Reselect image") { chooseStudioImage(image.id) }
        button("Up", "Bring image forward") { imageStore.reorder(image.id, true); images = imageStore.load(); selectLayer(image.id) }
        button("Down", "Send image backward") { imageStore.reorder(image.id, false); images = imageStore.load(); selectLayer(image.id) }
        button("Remove", "Remove image layer") {
            AlertDialog.Builder(this).setTitle("Remove this layer?")
                .setMessage("Your original image stays in Gallery.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove") { _, _ ->
                    imageStore.remove(image.id)
                    images = imageStore.load()
                    selectLayer("background")
                }.show()
        }
        imageLayerControls.addView(HorizontalScrollView(this).apply { addView(row) })
        val label = text("Opacity · ${(image.pose.opacity * 100).roundToInt()}%", 13f, secondary).apply {
            setPadding(0, dp(10), 0, 0)
        }
        imageLayerControls.addView(label)
        imageLayerControls.addView(SeekBar(this).apply {
            max = 100
            progress = (image.pose.opacity * 100).roundToInt()
            contentDescription = "Image layer opacity"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, n: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    label.text = "Opacity · $n%"
                    val pose = (inFlightImage ?: image).pose.copy(opacity = n / 100f)
                    setImagePose(image.id, pose, !isPressed)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    inFlightImage?.let { setImagePose(it.id, it.pose, true) }
                }
            })
        })
        imageLayerControls.addView(studioButton("Reset position") {
            setImagePose(image.id, ImagePose(), true)
            selectLayer(image.id)
        })
    }

    private fun chooseStudioImage(replaceId: String?, browseFiles: Boolean = false) {
        if (imageImportPending) return
        if (replaceId == null && images.size >= StudioImageStore.LIMIT) {
            Toast.makeText(this, "You can add up to six image layers.", Toast.LENGTH_SHORT).show()
            return
        }
        imageReplaceId = replaceId
        chooseImageSource(REQUEST_STUDIO_IMAGE, browseFiles)
    }

    private fun disclosure(parent: LinearLayout, title: String, opened: (() -> Unit)? = null): LinearLayout {
        val body = vertical().apply { visibility = View.GONE }
        val button = text("$title   +", 14f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(14), dp(5), dp(14), dp(5))
            background = rounded(cardColor, 14, borderColor)
            isFocusable = true
            isClickable = true
            setOnClickListener {
                val expand = body.visibility != View.VISIBLE
                body.visibility = if (expand) View.VISIBLE else View.GONE
                text = if (expand) "$title   −" else "$title   +"
                if (expand) opened?.invoke()
            }
        }
        parent.addView(button, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        parent.addView(body)
        return body
    }

    private fun buildPreview(root: LinearLayout) {
        val shell = FrameLayout(this).apply {
            background = rounded(Color.rgb(13, 15, 25), 29)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(29).toFloat())
                }
            }
        }
        preview = LivePreview().apply {
            contentDescription = "Animated wallpaper. Swipe to interact with the live scene."
            isFocusable = true
            isClickable = true
        }
        shell.addView(preview, FrameLayout.LayoutParams(-1, -1))

        widgetGrid = WidgetGridEditor(
            this,
            onPreview = { working ->
                stagedWidgets = working
                preview.invalidate()
            },
            onCommit = { working ->
                stagedWidgets = working
                widgetStore.save(working)
                refreshWidgetControls()
                preview.invalidate()
            },
            onSelection = { id ->
                selectedWidgetId = id
                refreshWidgetControls()
            }
        ).apply {
            visibility = View.GONE
        }
        shell.addView(widgetGrid, FrameLayout.LayoutParams(-1, -1))
        imageEditor = StudioImageEditor(
            this,
            findAt = { x, y ->
                images.asReversed().firstOrNull { layer ->
                    val w = preview.width.toFloat().coerceAtLeast(1f)
                    val h = preview.height.toFloat().coerceAtLeast(1f)
                    layer.pose.opacity > 0f && layer.pose.layout(w, h, layer.aspect).hit(x * w, y * h, dp(9).toFloat())
                }
            },
            onSelect = { id -> selectLayer(id) },
            onChange = ::setImagePose
        )
        shell.addView(imageEditor, FrameLayout.LayoutParams(-1, -1))

        // Keep the Home-screen composition intact. Scale both dimensions
        // together, instead of shortening the preview or overlaying its bottom.
        val metrics = resources.displayMetrics
        val size = Point(metrics.widthPixels, metrics.heightPixels)
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(size)
        val ratio = (size.y.toFloat() / size.x.coerceAtLeast(1)).coerceIn(.4f, 2.8f)
        val stage = object : FrameLayout(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val w = (View.MeasureSpec.getSize(widthMeasureSpec) - dp(10)).coerceAtLeast(1)
                val h = (View.MeasureSpec.getSize(heightMeasureSpec) - dp(10)).coerceAtLeast(1)
                val fitWidth = minOf(w, (h / ratio).roundToInt()).coerceAtLeast(1)
                val fitHeight = (fitWidth * ratio).roundToInt().coerceAtLeast(1)
                shell.layoutParams.width = fitWidth
                shell.layoutParams.height = fitHeight
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
        stage.addView(shell, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        activeSceneName = text("", 16f, ink, Typeface.BOLD)
        activeMechanicDescription = text("", 12f, secondary)
    }

    private fun buildOriginalRail(root: LinearLayout, title: String, indexes: List<Int>) {
        root.addView(text(title, 13f, secondary, Typeface.BOLD).apply {
            setPadding(0, dp(12), 0, dp(9))
        })
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        indexes.forEach { index ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(cardColor, 17, borderColor)
                clipToOutline = true
                isClickable = true
                isFocusable = true
                contentDescription = "Select ${HalynRenderer.PRESETS[index]} animated wallpaper. " +
                    (FluidMotionRenderer.description(index)
                        ?: CalmSlateRenderer.description(index)
                        ?: SmoothWallpaperRenderer.mechanicDescription(index)
                        ?: MaterialXRenderer.description(index)
                        ?: GlassOrbitCollectionRenderer.description(index)
                        ?: AuraCyberRenderer.description(index)
                        ?: "HALYN original effect")
                setOnClickListener {
                    prefs.setPreset(index)
                    refreshScene()
                    syncStarTracking()
                    syncMotionTracking()
                    preview.invalidate()
                    editorScroll.smoothScrollTo(0, 0)
                }
            }
            val artwork = SceneTilePreview(index).apply {
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            card.addView(artwork, LinearLayout.LayoutParams(-1, dp(166)))
            card.addView(text(HalynRenderer.PRESETS[index], 12f, ink, Typeface.BOLD).apply {
                maxLines = 2
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(7), dp(10), dp(9))
            }, LinearLayout.LayoutParams(-1, dp(51)))
            rail.addView(card, LinearLayout.LayoutParams(dp(149), dp(217)).apply {
                marginEnd = dp(10)
            })
            originalCards.add(index to card)
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(rail)
        }, LinearLayout.LayoutParams(-1, dp(226)))
    }

    private fun refreshOriginalCards() {
        if (originalCards.isEmpty()) return
        val selected = prefs.get().preset
        originalCards.forEach { (index, card) ->
            card.background = rounded(
                if (index == selected) Color.rgb(35, 42, 54) else cardColor,
                17,
                if (index == selected) ink else borderColor
            )
            card.isSelected = index == selected
        }
    }

    private fun buildScenes(root: LinearLayout) {
        root.addView(section("Fluid Motion",
            "Six smooth, continuously moving liquid wallpapers. No landscapes or decorative shapes."))
        buildOriginalRail(root, "Liquid, satin & ink",
            (FluidMotionRenderer.FIRST..FluidMotionRenderer.LAST).toList())
        root.addView(section("Space Exploration",
            "The original interactive Star Window remains unchanged."))
        buildOriginalRail(root, "Star Window", listOf(StarWindowRenderer.SCENE_INDEX))
        root.addView(section("Minimal Architecture",
            "One original sculptural scene, with restrained light and slow dimensional motion."))
        buildOriginalRail(root, "Graphite & light", listOf(MinimalArchitectureRenderer.SCENE_INDEX))
    }

    private fun refreshPhotoFitChoices() {
        if (!::photoFitChoices.isInitialized) return
        photoFitChoices.removeAllViews()
        val names = listOf("Fit", "Fill", "Auto")
        val current = prefs.get().photoFitMode
        names.forEachIndexed { index, label ->
            val selected = current == index
            val chip = text(label, 12f,
                if (selected) backgroundColor else ink,
                if (selected) Typeface.BOLD else Typeface.NORMAL
            ).apply {
                gravity = Gravity.CENTER
                background = rounded(
                    if (selected) ink else cardColor, 13, borderColor
                )
                isClickable = true
                isFocusable = true
                contentDescription = "$label image scaling, " +
                    if (selected) "selected" else "not selected"
                setOnClickListener {
                    prefs.setPhotoFitMode(index)
                    refreshPhotoFitChoices()
                    preview.invalidate()
                }
            }
            photoFitChoices.addView(
                chip,
                LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    if (index > 0) marginStart = dp(7)
                }
            )
        }
    }

    private fun buildGlassDock(root: LinearLayout) {
        root.removeAllViews()
        val toggle = Switch(this).apply {
            text = "Show on Home screen"
            setTextColor(ink)
            minimumHeight = dp(48)
            isEnabled = android.os.Build.VERSION.SDK_INT >= 34
            isChecked = isEnabled && prefs.raw.getBoolean(GlassDock.ENABLED, false)
            contentDescription = "Show the dock on Home screen only"
            setOnCheckedChangeListener { _, on ->
                prefs.raw.edit().putBoolean(GlassDock.ENABLED, on).apply()
                preview.invalidate()
                refreshDockStatus()
                refreshQuickControls()
            }
        }
        dockToggle = toggle
        root.addView(toggle)
        dockDrawStatus = text("", 12f, secondary).apply { setPadding(0, dp(2), 0, dp(3)) }
        dockStatus = text("", 12f, secondary).apply { setPadding(0, 0, 0, dp(12)) }
        root.addView(dockDrawStatus)
        root.addView(dockStatus)
        refreshDockDrawLabel()
        refreshDockStatus()
        root.addView(text("Material", 15f, ink, Typeface.BOLD).apply { setPadding(0, dp(3), 0, dp(4)) })
        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        fun preset(name: String, tint: Int, amount: Int, gloss: Int, frost: Int) {
            val active = prefs.raw.getInt(GlassDock.TINT, GlassDock.DEFAULT_TINT) == tint &&
                prefs.raw.getInt(GlassDock.TINT_AMOUNT, GlassDock.DEFAULT_TINT_AMOUNT) == amount &&
                prefs.raw.getInt(GlassDock.GLOSS, GlassDock.DEFAULT_GLOSS) == gloss &&
                prefs.raw.getInt(GlassDock.FROST, GlassDock.DEFAULT_FROST) == frost
            val button = studioButton(name, "$name glass material") {
                prefs.raw.edit().putInt(GlassDock.TINT, tint).putInt(GlassDock.TINT_AMOUNT, amount)
                    .putInt(GlassDock.GLOSS, gloss).putInt(GlassDock.FROST, frost).apply()
                buildGlassDock(root)
                preview.invalidate()
            }.apply {
                isSelected = active
                if (active) {
                    background = rounded(ink, 14)
                    setTextColor(backgroundColor)
                }
            }
            presets.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(5) })
        }
        preset("Clear", GlassDock.DEFAULT_TINT, GlassDock.DEFAULT_TINT_AMOUNT, GlassDock.DEFAULT_GLOSS, GlassDock.DEFAULT_FROST)
        preset("Smoked", Color.rgb(29, 34, 45), 58, 49, 21)
        preset("Frosted", Color.rgb(231, 237, 253), 28, 35, 85)
        root.addView(presets)

        val picked = prefs.raw.getInt(GlassDock.TINT, GlassDock.DEFAULT_TINT)
        val tintRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, 0)
        }
        val swatch = View(this).apply { background = rounded(picked, 11, borderColor) }
        tintRow.addView(swatch, LinearLayout.LayoutParams(dp(33), dp(33)).apply { marginEnd = dp(9) })
        tintRow.addView(text(hex(picked), 13f, secondary), LinearLayout.LayoutParams(0, -2, 1f))
        tintRow.addView(studioButton("Tint colour", "Choose dock tint colour") {
            ColorPickerDialog(this, picked) { color ->
                prefs.raw.edit().putInt(GlassDock.TINT, color or -0x1000000).apply()
                buildGlassDock(root)
                preview.invalidate()
            }.show()
        })
        root.addView(tintRow)
        fun slider(parent: LinearLayout, name: String, key: String, low: Int, high: Int, default: Int) {
            val current = prefs.raw.getInt(key, default).coerceIn(low, high)
            val label = text("$name · $current%", 13f, secondary).apply { setPadding(0, dp(7), 0, 0) }
            parent.addView(label)
            parent.addView(SeekBar(this).apply {
                contentDescription = name
                max = high - low
                progress = current - low
                progressTintList = ColorStateList.valueOf(ink)
                thumbTintList = ColorStateList.valueOf(ink)
                minimumHeight = dp(40)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val value = progress + low
                        label.text = "$name · $value%"
                        if (fromUser) {
                            prefs.raw.edit().putInt(key, value).apply()
                            preview.invalidate()
                            if (key == GlassDock.TINT_AMOUNT || key == GlassDock.GLOSS || key == GlassDock.FROST) {
                                for (i in 0 until presets.childCount) {
                                    (presets.getChildAt(i) as? TextView)?.let { chip ->
                                        chip.isSelected = false
                                        chip.background = rounded(cardColor, 14, borderColor)
                                        chip.setTextColor(ink)
                                    }
                                }
                            }
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            })
        }
        slider(root, "Tint amount", GlassDock.TINT_AMOUNT, 0, 100, GlassDock.DEFAULT_TINT_AMOUNT)
        slider(root, "Gloss", GlassDock.GLOSS, 0, 100, GlassDock.DEFAULT_GLOSS)
        slider(root, "Frost", GlassDock.FROST, 0, 100, GlassDock.DEFAULT_FROST)
        val placement = disclosure(root, "Placement & refraction")
        slider(placement, "Width", GlassDock.WIDTH, 60, 94, 86)
        slider(placement, "Bottom gap", GlassDock.GAP, 2, 12, GlassDock.DEFAULT_GAP)
        slider(placement, "Refraction", GlassDock.LENS, 10, 100, 60)
        root.addView(studioButton("Reset dock settings") {
            prefs.raw.edit().remove(GlassDock.WIDTH).remove(GlassDock.GAP).remove(GlassDock.LENS)
                .remove(GlassDock.TINT).remove(GlassDock.TINT_AMOUNT).remove(GlassDock.GLOSS).remove(GlassDock.FROST)
                .apply()
            buildGlassDock(root)
            preview.invalidate()
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
    }

    private fun refreshDockDrawLabel() {
        if (!::dockDrawStatus.isInitialized) return
        dockDrawStatus.text = when (previewDockMode) {
            GlassDockRenderer.Mode.OFF -> "Preview: off"
            GlassDockRenderer.Mode.REFRACTION -> "Preview: glass refraction"
            GlassDockRenderer.Mode.TINT -> "Preview: basic tint (refraction unavailable)"
        }
    }

    private fun refreshDockStatus() {
        if (!::dockStatus.isInitialized) return
        val installed = runCatching {
            WallpaperManager.getInstance(this).wallpaperInfo?.component ==
                ComponentName(this, HalynWallpaperService::class.java)
        }.getOrDefault(false)
        dockStatus.text = when {
            android.os.Build.VERSION.SDK_INT < 34 -> "Home-only dock needs Android 14 or newer."
            !prefs.raw.getBoolean(GlassDock.ENABLED, false) -> "Dock off. Turn it on to see it in the preview."
            !installed -> "Preview on. Tap Apply, then choose Home screen only."
            lastDockScope.getInt(GlassDock.SCOPE, 0) == WallpaperManager.FLAG_SYSTEM ->
                "Home-only wallpaper detected. Swipe Home to check the dock."
            else -> "Android hasn’t confirmed Home only. Set a separate Lock screen wallpaper, then apply HALYN to Home only."
        }
    }

    /**
     * Actual wallpaper widgets, independent of Samsung's launcher widgets.
     * The grid lives directly over HALYN's preview; drag/pinch uses in-memory
     * edits and only writes preferences when the gesture is complete.
     */
    private fun buildWidgetStudio(root: LinearLayout) {
        root.addView(text("Place widgets on the canvas, then adjust the selected one here.", 12f, secondary).apply {
            setPadding(0, 0, 0, dp(8))
        })
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val homeEdit = text("Edit widgets on Home screen  ↗", 14f, backgroundColor, Typeface.BOLD)
            .apply {
                gravity = Gravity.CENTER
                minHeight = dp(54)
                background = rounded(ink, 14)
                isClickable = true
                isFocusable = true
                contentDescription = "Edit and add HALYN wallpaper widgets directly on the home screen"
                setOnClickListener { requestHomeWidgetEditor() }
            }
        panel.addView(homeEdit, LinearLayout.LayoutParams(-1, dp(54)).apply {
            bottomMargin = dp(9)
        })

        widgetEditButton = text("Edit widgets in preview  ↗", 14f, ink, Typeface.BOLD)
            .apply {
                gravity = Gravity.CENTER
                minHeight = dp(52)
                background = rounded(Color.rgb(38, 39, 45), 14, borderColor)
                isClickable = true
                isFocusable = true
                contentDescription = "Open in-app preview widget editor"
                setOnClickListener { toggleWidgetEditor() }
            }
        panel.addView(widgetEditButton, LinearLayout.LayoutParams(-1, dp(52)))
        panel.addView(text(
            "On Home screen: add widgets over your actual wallpaper. Drag to place, " +
                "use corners to resize/rotate, pinch, and choose colours. " +
                "Preview editing is optional.",
            12f, secondary
        ).apply { setPadding(dp(2), dp(12), dp(2), dp(12)) })

        val snapRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            addView(text("Snap to 5% grid", 14f, ink, Typeface.BOLD),
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        val snapping = Switch(this).apply {
            isChecked = true
            contentDescription = "Snap widget positions to five percent grid"
            setOnCheckedChangeListener { _, value ->
                if (::widgetGrid.isInitialized) widgetGrid.snapEnabled = value
            }
        }
        snapRow.addView(snapping)
        panel.addView(snapRow)

        val addLabel = text("ADD WIDGET", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .14f
            setPadding(0, dp(13), 0, dp(9))
        }
        panel.addView(addLabel)

        val addRail = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (kind in WallpaperWidget.KINDS) {
            val label = WallpaperWidget.LABELS[kind] ?: kind
            val chip = text("+ $label", 12f, ink, Typeface.BOLD).apply {
                gravity = Gravity.CENTER
                setPadding(dp(13), 0, dp(13), 0)
                background = rounded(Color.rgb(38, 39, 45), 12, borderColor)
                isClickable = true
                isFocusable = true
                contentDescription = "Add $label wallpaper widget"
                setOnClickListener { addStudioWidget(kind) }
            }
            addRail.addView(chip, LinearLayout.LayoutParams(-2, dp(44)).apply {
                marginEnd = dp(7)
            })
        }
        panel.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(addRail)
        }, LinearLayout.LayoutParams(-1, dp(45)))

        widgetControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        panel.addView(widgetControls, LinearLayout.LayoutParams(-1, -2))
        root.addView(panel)
        refreshWidgetControls()
    }

    private fun showWidgetChoices() {
        val kinds = WallpaperWidget.KINDS
        val labels = kinds.map { WallpaperWidget.LABELS[it] ?: it }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Add a wallpaper widget").setItems(labels) { _, index ->
            addStudioWidget(kinds[index])
        }.show()
    }

    private fun addStudioWidget(kind: String) {
        if (selectedLayer != "widgets") selectLayer("widgets")
        if (!widgetStore.active()) widgetStore.activate(prefs.get())
        val added = widgetStore.add(kind) ?: run {
            Toast.makeText(this, "You can add up to 12 widgets.", Toast.LENGTH_SHORT).show()
            return
        }
        selectedWidgetId = added.id
        if (!editingWidgets) enterWidgetEditor()
        stagedWidgets = widgetStore.load()
        widgetGrid.replace(stagedWidgets.orEmpty(), added.id)
        refreshWidgetControls()
        refreshQuickControls()
        preview.invalidate()
    }

    private fun toggleWidgetEditor() {
        if (editingWidgets) {
            editingWidgets = false
            widgetGrid.visibility = View.GONE
            stagedWidgets = null
            widgetEditButton.text = "Edit widgets on preview  ↗"
            preview.invalidate()
            refreshWidgetControls()
        } else {
            enterWidgetEditor()
        }
        refreshQuickControls()
    }

    private fun enterWidgetEditor() {
        val items = widgetStore.activate(prefs.get())
        editingWidgets = true
        stagedWidgets = items
        selectedWidgetId = selectedWidgetId?.takeIf { id ->
            items.any { it.id == id }
        } ?: items.firstOrNull()?.id
        widgetGrid.replace(items, selectedWidgetId)
        widgetGrid.visibility = if (previewOnly) View.GONE else View.VISIBLE
        widgetEditButton.text = "Done editing  ✓"
        editorScroll.smoothScrollTo(0, 0)
        refreshWidgetControls()
        preview.invalidate()
    }

    private fun updateSelectedWidget(
        save: Boolean = true, operation: (WallpaperWidget) -> WallpaperWidget
    ) {
        val selectedId = selectedWidgetId ?: return
        val source = stagedWidgets ?: widgetStore.load()
        val updated = source.map { item ->
            if (item.id == selectedId) operation(item).safe() else item
        }
        stagedWidgets = updated
        if (::widgetGrid.isInitialized && editingWidgets) {
            widgetGrid.replace(updated, selectedId)
        }
        if (save) widgetStore.save(updated)
        preview.invalidate()
    }

    private fun refreshWidgetControls() {
        if (!::widgetControls.isInitialized) return
        widgetControls.removeAllViews()
        val selectedId = selectedWidgetId
        val item = (stagedWidgets ?: widgetStore.load()).firstOrNull {
            it.id == selectedId
        }
        if (item == null) {
            widgetControls.addView(text(
                if (editingWidgets) "Choose a widget or add one above."
                else "Open Edit to place and customise wallpaper widgets.",
                12f, secondary
            ).apply { setPadding(0, dp(11), 0, dp(3)) })
            return
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(15), 0, dp(8))
        }
        heading.addView(text(
            "SELECTED · " + (WallpaperWidget.LABELS[item.kind] ?: item.kind).uppercase(Locale.getDefault()),
            11f, subtle, Typeface.BOLD
        ), LinearLayout.LayoutParams(0, -2, 1f))
        val remove = text("Remove", 12f, ink, Typeface.BOLD).apply {
            isClickable = true
            isFocusable = true
            setPadding(dp(10), dp(9), dp(10), dp(9))
            contentDescription = "Remove selected wallpaper widget"
            setOnClickListener {
                widgetStore.delete(item.id)
                val list = widgetStore.load()
                stagedWidgets = list
                selectedWidgetId = list.firstOrNull()?.id
                if (::widgetGrid.isInitialized) widgetGrid.replace(list, selectedWidgetId)
                refreshWidgetControls()
                preview.invalidate()
            }
        }
        heading.addView(remove)
        widgetControls.addView(heading)

        fun slider(title: String, current: Float, min: Float, max: Float,
                   format: (Float) -> String,
                   change: (WallpaperWidget, Float) -> WallpaperWidget) {
            val labelRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            labelRow.addView(text(title, 13f, ink, Typeface.BOLD),
                LinearLayout.LayoutParams(0, -2, 1f))
            val readout = text(format(current), 12f, secondary)
            labelRow.addView(readout)
            widgetControls.addView(labelRow)
            val seek = SeekBar(this).apply {
                this.max = 100
                progress = (((current-min)/(max-min))*100f)
                    .roundToInt().coerceIn(0, 100)
                progressTintList = ColorStateList.valueOf(ink)
                thumbTintList = ColorStateList.valueOf(ink)
                contentDescription = title + " for selected wallpaper widget"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val v = min + (max-min)*value/100f
                        readout.text = format(v)
                        updateSelectedWidget(save = false) { change(it, v) }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) {
                        stagedWidgets?.let { widgetStore.save(it) }
                    }
                })
            }
            widgetControls.addView(seek, LinearLayout.LayoutParams(-1, dp(45)))
        }

        slider("Size", item.scale, .35f, 2.5f,
            { String.format(Locale.US, "%.0f%%", it*100) },
            { w, value -> w.copy(scale = value) })
        slider("Rotation", item.rotation, -180f, 180f,
            { String.format(Locale.US, "%.0f°", it) },
            { w, value -> w.copy(rotation = value) })

        widgetControls.addView(text("COLOUR", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .13f
            setPadding(0, dp(8), 0, dp(8))
        })
        val paletteRail = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val shades = listOf(
            Color.WHITE, Color.rgb(176, 182, 190),
            Color.rgb(242, 185, 113), Color.rgb(241, 104, 112),
            Color.rgb(140, 189, 251), Color.rgb(176, 153, 231)
        )
        shades.forEach { shade ->
            val chip = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(shade)
                    setStroke(dp(if (shade == item.color) 3 else 1),
                        if (shade == item.color) ink else borderColor)
                }
                isClickable = true
                isFocusable = true
                contentDescription = "Use widget colour " + hex(shade)
                setOnClickListener {
                    updateSelectedWidget { it.copy(color = shade) }
                    refreshWidgetControls()
                }
            }
            paletteRail.addView(chip, LinearLayout.LayoutParams(dp(37), dp(37)).apply {
                marginEnd = dp(9)
            })
        }
        val custom = text("Custom…", 12f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener {
                ColorPickerDialog(this@MainActivity, item.color) { shade ->
                    updateSelectedWidget { it.copy(color = shade) }
                    refreshWidgetControls()
                }.show()
            }
        }
        paletteRail.addView(custom, LinearLayout.LayoutParams(-2, dp(40)))
        widgetControls.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(paletteRail)
        }, LinearLayout.LayoutParams(-1, dp(43)))

        if (item.kind == "text") {
            val changeText = text("Edit label  ›  " + item.label, 13f, ink, Typeface.BOLD).apply {
                minHeight = dp(48)
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                contentDescription = "Edit custom wallpaper text"
                setOnClickListener {
                    val input = EditText(this@MainActivity).apply {
                        setText(item.label)
                        setSelection(text.length)
                        filters = arrayOf(android.text.InputFilter.LengthFilter(48))
                        isSingleLine = true
                    }
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Wallpaper label")
                        .setView(input)
                        .setPositiveButton("Save") { _, _ ->
                            updateSelectedWidget {
                                it.copy(label = input.text.toString().take(48))
                            }
                            refreshWidgetControls()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            widgetControls.addView(changeText)
        }
    }

    private fun buildDepthStudio(root: LinearLayout, depth: LinearLayout) {
        root.addView(activeMechanicDescription.apply { setPadding(0, 0, 0, dp(8)) })
        importButton = text("Choose photo", 14f, backgroundColor, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(52)
            background = rounded(ink, 14)
            isClickable = true
            isFocusable = true
            setOnClickListener { if (!importingPhoto) chooseWallpaperPhoto() }
        }
        root.addView(importButton, LinearLayout.LayoutParams(-1, -2))
        root.addView(text("Browse device files", 12f, secondary, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            isFocusable = true
            isClickable = true
            setOnClickListener { if (!importingPhoto) chooseWallpaperPhoto(browseFiles = true) }
        })
        photoButton = text("Use saved photo", 14f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            background = rounded(cardColor, 14, borderColor)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                prefs.setPreset(PhotoWallpaperStore.SCENE_INDEX)
                refreshScene()
                syncStarTracking()
                syncMotionTracking()
                preview.invalidate()
                editorScroll.smoothScrollTo(0, 0)
            }
        }
        root.addView(photoButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        photoSettings = vertical()
        root.addView(photoSettings)
        photoSettings.addView(text("Photo framing", 13f, secondary, Typeface.BOLD).apply {
            setPadding(0, dp(13), 0, dp(6))
        })
        photoFitChoices = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        photoSettings.addView(photoFitChoices, LinearLayout.LayoutParams(-1, dp(48)))
        refreshPhotoFitChoices()
        photoSettings.addView(text(
            "Fit keeps the whole photo. Fill crops the edges. Auto only fills when the crop is small.",
            12f, secondary
        ).apply { setPadding(dp(2), dp(7), dp(2), dp(5)) })


        // Curated file titles resolve through the Commons API to current real thumbnails.
        // No proprietary or generated wallpaper is bundled with the application.
        onlineGallery = CommonsGalleryView(this) { item ->
            prefs.raw.edit()
                .putString("online_title", item.name)
                .putString("online_source", item.sourcePage)
                .putString("online_artist", item.artist)
                .putString("online_license", item.license)
                .putString("online_license_url", item.licenseUrl)
                .putString("online_resolution", item.dimensionLabel)
                .putBoolean("depth_enabled", false)
                .apply()
            prefs.photoImported()
            refreshScene()
            preview.invalidate()
            maybeAutoMaskAfterImport()
            editorScroll.smoothScrollTo(0, 0)
        }
        depth.addView(section("Photo cutout",
            "Lift a subject out of the background photo. It stays aligned when the photo is reframed. To add a movable image instead, tap + Add."))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(13), dp(17), dp(16))
        }
        onlineCredit = text("", 12f, secondary).apply {
            isClickable = true
            isFocusable = true
            setPadding(dp(4), dp(7), dp(4), dp(12))
            contentDescription = "Open artwork source and license"
            setOnClickListener {
                val link = prefs.raw.getString("online_source", "").orEmpty()
                if (link.startsWith("https://commons.wikimedia.org/")) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                    } catch (_: Exception) {
                        Toast.makeText(this@MainActivity, "Could not open source", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        panel.addView(onlineCredit)
        fun action(label: String, tip: String, click: () -> Unit) {
            panel.addView(text(label + "  ›", 13f, ink, Typeface.BOLD).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                minHeight = dp(52)
                background = rounded(Color.rgb(37, 39, 45), 12, borderColor)
                isClickable = true
                isFocusable = true
                contentDescription = label + ". " + tip
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            })
        }
        action("Cut out subject automatically", "Find the main person or object and place it in front") {
            startAutomaticMask()
        }
        maskStatus = text(
            "One tap finds the main person or object. If it misses, trace it by hand.",
            12f, secondary
        ).apply {
            setPadding(dp(4), dp(6), dp(4), dp(12))
            isFocusable = true
            contentDescription = "Automatic subject masking status"
        }
        panel.addView(maskStatus)
        addToggle(panel, "Auto cutout for new photos",
            "Find the main subject whenever you choose a photo",
            prefs.raw.getBoolean("auto_mask_on_import", false)) {
            prefs.raw.edit().putBoolean("auto_mask_on_import", it).apply()
        }
        action("Trace by hand", "Draw around the person or object to put it in front") {
            DepthMaskEditor(this) {
                prefs.setDepthEnabled(true)
                refreshScene()
                preview.invalidate()
            }.show()
        }
        action("Add a cutout from files", "Choose a transparent PNG or WebP") {
            chooseDepthForeground()
        }
        action("Remove subject layer", "Remove the foreground without deleting the photo") {
            DepthLayerStore(applicationContext).clear()
            prefs.setDepthEnabled(false)
            if (::depthToggle.isInitialized) depthToggle.isChecked = false
            preview.invalidate()
            Toast.makeText(this, "Subject removed", Toast.LENGTH_SHORT).show()
        }
        val layerSwitchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(71)
        }
        layerSwitchRow.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Subject in front of clock", 14f, ink, Typeface.BOLD))
            addView(text("Enable after an automatic or manual cutout", 12f, secondary))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        depthToggle = Switch(this).apply {
            isChecked = prefs.get().depthEnabled && DepthLayerStore(applicationContext).available()
            contentDescription = "Subject foreground layer enabled"
            setOnCheckedChangeListener { _, checked ->
                if (checked && !DepthLayerStore(applicationContext).available()) {
                    isChecked = false
                    Toast.makeText(this@MainActivity, "Create a subject cutout first", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.setDepthEnabled(checked)
                    preview.invalidate()
                }
            }
        }
        layerSwitchRow.addView(depthToggle)
        panel.addView(layerSwitchRow)
        addToggle(panel, "Gentle parallax",
            "Optional movement from the phone sensors",
            prefs.get().gyroMode != 0) {
            prefs.setGyroMode(if (it) 1 else 0)
            syncMotionTracking()
            preview.invalidate()
        }
        addSlider(panel, "Depth response", prefs.get().depthStrength, 0f, 1.5f) {
            prefs.setDepthStrength(it)
        }
        depth.addView(panel)
        val live = disclosure(root, "Built-in live wallpapers")
        buildScenes(live)
        // The old presets were available to the renderer, but never reachable
        // from this editor. Keep the gallery compact by loading one rail on demand.
        val curated = (FluidMotionRenderer.FIRST..FluidMotionRenderer.LAST).toSet() +
            StarWindowRenderer.SCENE_INDEX + MinimalArchitectureRenderer.SCENE_INDEX + PhotoWallpaperStore.SCENE_INDEX
        lateinit var extra: LinearLayout
        extra = disclosure(live, "More live wallpapers") {
            if (extra.childCount == 0) {
                buildOriginalRail(extra, "All remaining live scenes", HalynRenderer.PRESETS.indices.filter { it !in curated && !HalynRenderer.PRESETS[it].startsWith("Retired") })
            }
        }
        val online = disclosure(root, "Browse online photos") {
            if (!galleryLoaded) {
                galleryLoaded = true
                onlineGallery.loadInitial()
            }
        }
        online.addView(onlineGallery)
    }

    private fun maybeAutoMaskAfterImport() {
        // Auto detection is opt-in. Photo replacement itself never depends on ML.
        if (prefs.raw.getBoolean("auto_mask_on_import", false)) startAutomaticMask()
    }

    private fun startAutomaticMask() {
        if (!PhotoWallpaperStore(applicationContext).available()) {
            Toast.makeText(this, "Select an image first", Toast.LENGTH_SHORT).show()
            return
        }
        autoSubject.start(
            onProgress = { status ->
                if (::maskStatus.isInitialized && !isFinishing && !isDestroyed) {
                    maskStatus.text = status
                }
            },
            onComplete = { success, status ->
                if (isFinishing || isDestroyed) return@start
                if (::maskStatus.isInitialized) maskStatus.text = status
                if (success) {
                    // A cutout is a photo-layer edit, not an edit to the clock.
                    if (::depthToggle.isInitialized) depthToggle.isChecked = true
                    refreshScene()
                    preview.invalidate()
                } else if (!status.contains("already being processed")) {
                    Toast.makeText(this, status, Toast.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun chooseDepthForeground() {
        if (!PhotoWallpaperStore(this).available()) {
            Toast.makeText(this, "Choose a background photo first", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }, REQUEST_DEPTH_LAYER)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No image picker available", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildFluidGestures(root: LinearLayout) {
        root.addView(section("Gesture Studio",
            "Record a finger motion and choose the effect it triggers."))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(16), dp(17), dp(16))
        }
        panel.addView(text("Assign a ripple, whirlpool, current push, light bloom, calm or surge to any recorded path.", 13f, secondary))
        panel.addView(text("Record and manage gestures  ›", 14f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(40, 42, 47), 13, borderColor)
            minHeight = dp(54)
            isClickable = true
            isFocusable = true
            contentDescription = "Open recorder for custom fluid gestures"
            setOnClickListener {
                FluidGestureStudio(this@MainActivity, FluidGestures(this@MainActivity)) { action, x, y ->
                    preview.triggerFluidEffect(action, x, y)
                }.show()
            }
        }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(12) })
        panel.addView(text(
            "One UI may intercept home-screen swipes. The in-app recorder always receives the full stroke.",
            11f, secondary
        ).apply { setPadding(0, dp(12), 0, 0) })
        root.addView(panel)
    }

    private fun chooseWallpaperPhoto(browseFiles: Boolean = false) =
        chooseImageSource(REQUEST_WALLPAPER_IMAGE, browseFiles)

    private fun chooseImageSource(request: Int, browseFiles: Boolean) {
        if (!browseFiles) {
            try {
                startActivityForResult(Intent(MediaStore.ACTION_PICK_IMAGES).apply {
                    type = "image/*"
                }, request)
                return
            } catch (_: android.content.ActivityNotFoundException) {
                // Fall back to the system file picker on devices without Photo Picker.
            }
        }
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }, request)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No image picker available", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildColours(root: LinearLayout) {
        root.addView(section("Colour", "Find the right atmosphere."))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        palettes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panel.addView(palettes, LinearLayout.LayoutParams(-1, dp(53)))

        val divider = View(this).apply { setBackgroundColor(borderColor) }
        panel.addView(divider, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(12)
            bottomMargin = dp(13)
        })

        val pickerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        activeColourName = text("", 13f, secondary, Typeface.NORMAL)
        pickerRow.addView(activeColourName, LinearLayout.LayoutParams(0, -2, 1f))
        val edit = text("Edit colour  ›", 13f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(10), 0, 0, 0)
            isFocusable = true
            isClickable = true
            contentDescription = "Open full colour picker, with hue, saturation, brightness and HEX"
            setOnClickListener { openColourEditor() }
        }
        pickerRow.addView(edit, LinearLayout.LayoutParams(-2, dp(48)))
        panel.addView(pickerRow)

        panel.addView(View(this).apply { setBackgroundColor(borderColor) },
            LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(14)
                bottomMargin = dp(14)
            })
        fourColorToggle = Switch(this).apply {
            text = "Four-colour palette"
            setTextColor(ink)
            textSize = 15f
            minHeight = dp(48)
            isChecked = prefs.get().fourColorsEnabled
            contentDescription = "Use four independently selected colours on this wallpaper"
            setOnCheckedChangeListener { _, checked ->
                if (checked != prefs.get().fourColorsEnabled) {
                    prefs.setFourColorsEnabled(checked)
                    refreshFourColors()
                    preview.invalidate()
                }
            }
        }
        panel.addView(fourColorToggle, LinearLayout.LayoutParams(-1, dp(48)))
        panel.addView(text(
            "Each wallpaper remembers its four colours. Tap a swatch to edit it. " +
                "Turn this off to restore the wallpaper's original palette.",
            12f, secondary
        ).apply { setPadding(0, dp(4), 0, dp(10)) })
        fourColorSwatches = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panel.addView(fourColorSwatches, LinearLayout.LayoutParams(-1, dp(65)))
        panel.addView(text("SAVE & REUSE", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .13f
            setPadding(0, dp(15), 0, dp(10))
        })
        val savedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val saveButton = text("Save these colours", 13f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(39, 40, 44), 13, borderColor)
            isClickable = true
            isFocusable = true
            minHeight = dp(48)
            contentDescription = "Save the current colour settings under a reusable name"
            setOnClickListener { saveCurrentPaletteDialog() }
        }
        savedRow.addView(saveButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        val chooseButton = text("Saved presets", 13f, backgroundColor, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(ink, 13)
            isClickable = true
            isFocusable = true
            minHeight = dp(48)
            contentDescription = "Choose a saved colour palette or a built-in calm preset"
            setOnClickListener { showSavedPaletteDialog() }
        }
        savedRow.addView(chooseButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            marginStart = dp(8)
        })
        panel.addView(savedRow)
        root.addView(panel)
        refreshFourColors()
    }

    private fun saveCurrentPaletteDialog() {
        val nameField = EditText(this).apply {
            hint = "e.g. Quiet charcoal"
            isSingleLine = true
            setTextColor(ink)
            setHintTextColor(secondary)
            contentDescription = "Name for saved colour preset"
            filters = arrayOf(android.text.InputFilter.LengthFilter(32))
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Save colour preset")
            .setMessage("Remember this shade and four-colour settings for other wallpapers.")
            .setView(nameField)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val ok = savedPalettes.save(nameField.text.toString(), prefs.get())
                Toast.makeText(this,
                    if (ok) "Colour preset saved" else "Enter a name first",
                    Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showSavedPaletteDialog() {
        val builtIns = SavedPalettes.CALM_SETS
        val personal = savedPalettes.list()
        val all = builtIns + personal
        val options = all.mapIndexed { index, item ->
            (if (index < builtIns.size) "CALM  ·  " else "SAVED  ·  ") + item.name
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Colour presets")
            .setItems(options) { _, selected ->
                savedPalettes.apply(all[selected], prefs)
                refreshPalette()
                refreshFourColors()
                refreshScene()
                preview.invalidate()
                originalCards.forEach { (_, card) ->
                    (card.getChildAt(0) as? View)?.invalidate()
                }
                Toast.makeText(this, "Colours applied", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Delete saved") { _, _ -> showDeletePaletteDialog() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showDeletePaletteDialog() {
        val personal = savedPalettes.list()
        if (personal.isEmpty()) {
            Toast.makeText(this, "No saved presets yet", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete saved preset")
            .setItems(personal.map { it.name }.toTypedArray()) { _, index ->
                val chosen = personal[index]
                AlertDialog.Builder(this)
                    .setTitle("Delete " + chosen.name + "?")
                    .setMessage("Other wallpapers and their saved colours stay unchanged.")
                    .setPositiveButton("Delete") { _, _ ->
                        savedPalettes.remove(chosen.name)
                        Toast.makeText(this, "Preset deleted", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildClock(root: LinearLayout) {
        root.addView(text("Off hides clocks without removing other widgets.", 12f, secondary))
        root.addView(text("Use Widgets to move, resize or colour a placed clock.", 12f, secondary).apply {
            setPadding(0, 0, 0, dp(8))
        })
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(17), dp(17), dp(17))
        }
        panel.addView(text("CLOCK FACE", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .15f
            setPadding(0, 0, 0, dp(8))
        })

        clockStyles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val stylesRail = HorizontalScrollView(this).apply {
            clipToPadding = false
            isHorizontalScrollBarEnabled = false
            addView(clockStyles)
        }
        panel.addView(stylesRail, LinearLayout.LayoutParams(-1, dp(55)))

        clockOptionsPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        clockOptionsPanel.addView(text("PLACEMENT", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .15f
            setPadding(0, dp(14), 0, dp(10))
        })
        clockPositions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        clockOptionsPanel.addView(clockPositions, LinearLayout.LayoutParams(-1, dp(45)))

        clockOptionsPanel.addView(text("FONT", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .15f
            setPadding(0, dp(18), 0, dp(9))
        })
        clockFonts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        clockOptionsPanel.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(clockFonts)
        }, LinearLayout.LayoutParams(-1, dp(48)))
        clockOptionsPanel.addView(text("FONT LIBRARY", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .15f
            setPadding(0, dp(16), 0, dp(7))
        })
        fontLibraryButton = text("", 14f, ink, Typeface.BOLD).apply {
            background = rounded(Color.rgb(35, 36, 43), 13)
            minimumHeight = dp(52)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            isFocusable = true
            isClickable = true
            contentDescription = "Browse and manage imported clock fonts"
            setOnClickListener { openImportedFontLibrary() }
        }
        clockOptionsPanel.addView(fontLibraryButton, LinearLayout.LayoutParams(-1, -2))
        clockOptionsPanel.addView(text(
            "No HALYN font-count or file-size cap. Uses your available device storage.",
            11f, secondary
        ).apply { setPadding(dp(3), dp(9), dp(3), dp(4)) })
        clockOptionsPanel.addView(text("Add fonts  .ttf / .otf / .ttc  ↗", 13f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            minimumHeight = dp(46)
            isFocusable = true
            isClickable = true
            contentDescription = "Import one or more OpenType or TrueType clock fonts"
            setOnClickListener { chooseClockFont() }
        })
        val editClockRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(77)
        }
        editClockRow.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Move clock on Home screen", 14f, ink, Typeface.BOLD))
            addView(text("5% snap grid · Drag and tap X to finish", 12f, secondary).apply {
                setPadding(0, dp(5), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        clockPlacementToggle = Switch(this).apply {
            isChecked = false
            contentDescription = "Enter live home-screen clock placement mode"
            thumbTintList = ColorStateList.valueOf(ink)
            trackTintList = ColorStateList.valueOf(Color.rgb(72, 73, 80))
            setOnCheckedChangeListener { _, checked -> if (checked) requestClockPlacement() }
        }
        editClockRow.addView(clockPlacementToggle)
        clockOptionsPanel.addView(editClockRow)
        val separator = View(this).apply { setBackgroundColor(borderColor) }
        clockOptionsPanel.addView(separator, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(16)
        })
        addToggle(clockOptionsPanel, "24-hour time", "Use the system time zone", prefs.get().clock24h) {
            prefs.setClock24h(it)
            preview.invalidate()
        }
        addToggle(clockOptionsPanel, "Date", "Show today's date beneath the clock", prefs.get().clockDate) {
            prefs.setClockDate(it)
            preview.invalidate()
        }
        addToggle(clockOptionsPanel, "Seconds", "Animate the seconds indicator", prefs.get().clockSeconds) {
            prefs.setClockSeconds(it)
            preview.invalidate()
        }
        addToggle(clockOptionsPanel, "Accent colour", "Match the palette before using Widgets", prefs.get().clockAccent) {
            prefs.setClockAccent(it)
            preview.invalidate()
        }
        panel.addView(clockOptionsPanel)
        root.addView(panel)
    }

    private fun refreshClockFonts() {
        if (!::clockFonts.isInitialized) return
        clockFonts.removeAllViews()
        val state = prefs.get()

        ClockFontStore.names.forEachIndexed { index, label ->
            val active = state.clockFont == index
            val chip = text("$label  12:34", 12f,
                if (active) backgroundColor else ink,
                Typeface.NORMAL
            ).apply {
                gravity = Gravity.CENTER
                typeface = ClockFontStore.presetTypeface(index)
                    ?: Typeface.create("sans-serif-light", Typeface.NORMAL)
                setPadding(dp(13), 0, dp(13), 0)
                background = rounded(if (active) ink else Color.rgb(36, 37, 44), 13)
                minHeight = dp(44)
                isClickable = true
                isFocusable = true
                contentDescription = "Clock font preset: $label" +
                    if (active) ", selected" else ", available"
                setOnClickListener {
                    prefs.setClockFont(index)
                    if (prefs.get().clockStyle == 0) {
                        prefs.setClockStyle(1)
                        refreshClockStyles()
                    }
                    refreshClockFonts()
                    preview.invalidate()
                }
            }
            clockFonts.addView(chip, LinearLayout.LayoutParams(-2, dp(44)).apply {
                marginEnd = dp(7)
            })
        }

        if (::fontLibraryButton.isInitialized) {
            val imported = ClockFontStore.list(this)
            val chosen = imported.firstOrNull { it.id == state.clockFontId }
            val display = if (state.clockFont == 6 && chosen != null) {
                "Imported fonts (${imported.size})  ·  ${chosen.name}  ›"
            } else {
                "Imported fonts (${imported.size})  ·  Browse & manage  ›"
            }
            fontLibraryButton.text = display
            fontLibraryButton.typeface =
                if (state.clockFont == 6 && chosen != null)
                    ClockFontStore.preview(this, chosen.id) ?: Typeface.DEFAULT
                else Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontLibraryButton.contentDescription = display
        }
    }

    private fun selectClockFont(id: String) {
        prefs.selectImportedClockFont(id)
        // Selecting a font should immediately show the result in the studio,
        // even when the clock had previously been switched off.
        if (prefs.get().clockStyle == 0) {
            prefs.setClockStyle(1)
            refreshClockStyles()
        }
        refreshClockFonts()
        preview.invalidate()
    }

    private fun openImportedFontLibrary() {
        val fonts = ClockFontStore.list(this)
        if (fonts.isEmpty()) {
            chooseClockFont()
            return
        }
        val adapter = object : ArrayAdapter<ClockFontStore.ImportedFont>(
            this, android.R.layout.simple_list_item_1, fonts
        ) {
            override fun getView(
                position: Int, convertView: View?, parent: ViewGroup
            ): View {
                val cell = super.getView(position, convertView, parent) as TextView
                val item = getItem(position) ?: return cell
                val kb = item.bytes / 1024.0
                val sizeLabel = if (kb < 1024.0) {
                    "%.0f KB".format(Locale.ROOT, kb)
                } else {
                    "%.1f MB".format(Locale.ROOT, kb / 1024.0)
                }
                cell.text = "${item.name}  ·  12:34\n$sizeLabel · Long-press to remove"
                cell.typeface = ClockFontStore.preview(this@MainActivity, item.id)
                    ?: Typeface.DEFAULT
                cell.setTextColor(ink)
                cell.textSize = 15f
                cell.maxLines = 2
                cell.setPadding(dp(17), dp(12), dp(17), dp(12))
                cell.setBackgroundColor(cardColor)
                return cell
            }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Imported fonts (${fonts.size})")
            .setAdapter(adapter) { _, position -> selectClockFont(fonts[position].id) }
            .setPositiveButton("Add more") { _, _ -> chooseClockFont() }
            .setNegativeButton("Close", null)
            .create()
        dialog.setOnShowListener {
            dialog.listView.setOnItemLongClickListener { _, _, position, _ ->
                val font = fonts[position]
                AlertDialog.Builder(this)
                    .setTitle("Remove ${font.name}?")
                    .setMessage("Only the copy stored in HALYN will be deleted.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove") { _, _ ->
                        if (ClockFontStore.remove(this, font.id)) {
                            prefs.removedImportedClockFont(font.id)
                            refreshClockFonts()
                            preview.invalidate()
                            dialog.dismiss()
                            openImportedFontLibrary()
                        } else {
                            Toast.makeText(this, "Unable to remove font", Toast.LENGTH_SHORT).show()
                        }
                    }.show()
                true
            }
        }
        dialog.show()
    }

    private fun chooseClockFont() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(pick, REQUEST_CLOCK_FONT)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No document picker available", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestHomeWidgetEditor() {
        if (!Settings.canDrawOverlays(this)) {
            awaitingWidgetOverlayPermission = true
            Toast.makeText(this,
                "Allow HALYN to draw over apps only while editing wallpaper widgets",
                Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + packageName)))
            } catch (_: android.content.ActivityNotFoundException) {
                awaitingWidgetOverlayPermission = false
                Toast.makeText(this, "Overlay permission settings unavailable",
                    Toast.LENGTH_LONG).show()
            }
            return
        }
        launchHomeWidgetEditor()
    }

    private fun launchHomeWidgetEditor() {
        awaitingWidgetOverlayPermission = false
        if (!Settings.canDrawOverlays(this)) return
        try {
            // Foreground overlay exists only during a user-initiated edit session.
            startForegroundService(Intent(this, HomeWidgetEditorService::class.java))
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) {
            Toast.makeText(this,
                "Could not open the on-home-screen widget editor", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestClockPlacement() {
        if (prefs.get().clockStyle == 0) {
            Toast.makeText(this, "Select a clock face first", Toast.LENGTH_SHORT).show()
            clockPlacementToggle.isChecked = false
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            awaitingClockOverlayPermission = true
            Toast.makeText(this, "Allow HALYN to draw over apps for this editor only", Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + packageName)))
            } catch (_: android.content.ActivityNotFoundException) {
                awaitingClockOverlayPermission = false
                clockPlacementToggle.isChecked = false
                Toast.makeText(this, "Overlay permission settings unavailable", Toast.LENGTH_LONG).show()
            }
            return
        }
        launchClockPlacement()
    }

    private fun launchClockPlacement() {
        awaitingClockOverlayPermission = false
        if (!Settings.canDrawOverlays(this)) {
            clockPlacementToggle.isChecked = false
            return
        }
        try {
            startForegroundService(Intent(this, ClockPlacementService::class.java))
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(home)
        } catch (_: RuntimeException) {
            clockPlacementToggle.isChecked = false
            Toast.makeText(this, "Could not open home-screen clock editor", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_STUDIO_IMAGE) {
            val replace = imageReplaceId
            imageReplaceId = null
            if (resultCode == RESULT_OK) {
                val uri = data?.data ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                if (uri == null) {
                    Toast.makeText(this, "No image was selected.", Toast.LENGTH_SHORT).show()
                    return
                }
                imageImportPending = true
                Toast.makeText(this, "Adding image layer…", Toast.LENGTH_SHORT).show()
                Thread {
                    val imported = imageStore.install(uri, replace)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        imageImportPending = false
                        if (imported == null) {
                            Toast.makeText(this, "Could not add that image. Try a different photo.", Toast.LENGTH_LONG).show()
                        } else {
                            images = imageStore.load()
                            selectLayer(imported.id)
                            editorScroll.smoothScrollTo(0, 0)
                        }
                    }
                }.start()
            }
            return
        }
        if (requestCode == REQUEST_WALLPAPER_IMAGE && resultCode == RESULT_OK) {
            if (importingPhoto) return
            val uri = data?.data ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (uri == null) {
                Toast.makeText(this, "No photo was returned. Try Browse device files.", Toast.LENGTH_LONG).show()
                return
            }
            importingPhoto = true
            importButton.isEnabled = false
            importButton.text = "Importing photo…"
            refreshQuickControls()
            Thread {
                val installed = PhotoWallpaperStore(applicationContext).install(uri)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    importingPhoto = false
                    importButton.isEnabled = true
                    if (installed) {
                        prefs.raw.edit()
                            .remove("online_source").remove("online_artist")
                            .remove("online_license").remove("online_license_url")
                            .remove("online_resolution")
                            .putString("online_title", "My image").apply()
                        prefs.photoImported()
                        refreshScene()
                        syncStarTracking()
                        syncMotionTracking()
                        preview.invalidate()
                        maybeAutoMaskAfterImport()
                        editorScroll.smoothScrollTo(0, 0)
                        Toast.makeText(this, "Photo ready to preview", Toast.LENGTH_SHORT).show()
                    } else {
                        refreshScene()
                        Toast.makeText(this, "Couldn’t open that image. Try a different photo under 48 MB.", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
            return
        }
        if (requestCode == REQUEST_DEPTH_LAYER && resultCode == RESULT_OK && data?.data != null) {
            val chosen = data.data!!
            Thread {
                val installed = DepthLayerStore(applicationContext).installTransparentLayer(chosen)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (installed) {
                        prefs.setDepthEnabled(true)
                        if (::depthToggle.isInitialized) depthToggle.isChecked = true
                        prefs.setPreset(PhotoWallpaperStore.SCENE_INDEX)
                        refreshScene()
                        preview.invalidate()
                        Toast.makeText(this, "Transparent subject installed", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Use a transparent PNG or WebP matching the photo aspect ratio", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
            return
        }
        if (requestCode == REQUEST_CLOCK_FONT && resultCode == RESULT_OK && data != null) {
            val uris = linkedSetOf<Uri>()
            data.data?.let { uris.add(it) }
            data.clipData?.let { clips ->
                for (index in 0 until clips.itemCount) {
                    clips.getItemAt(index).uri?.let { uris.add(it) }
                }
            }
            if (uris.isEmpty()) return

            Toast.makeText(this, "Importing ${uris.size} font file(s)", Toast.LENGTH_SHORT).show()
            // Stream from SAF on an IO thread so large font libraries do not
            // freeze the Android UI during import or validation.
            Thread {
                val saved = mutableListOf<String>()
                var rejected = 0
                for (uri in uris) {
                    val id = ClockFontStore.install(applicationContext, uri)
                    if (id != null) saved.add(id) else rejected++
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (saved.isNotEmpty()) selectClockFont(saved.last())
                    else refreshClockFonts()
                    val status = when {
                        saved.isNotEmpty() && rejected == 0 ->
                            "${saved.size} font(s) added to HALYN"
                        saved.isNotEmpty() ->
                            "${saved.size} font(s) added · $rejected invalid or unavailable"
                        else -> "No valid .ttf, .otf, or .ttc fonts found"
                    }
                    Toast.makeText(this, status, Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    private fun refreshClockStyles() {
        clockStyles.removeAllViews()
        val names = listOf("Off", "Digital", "Stacked", "Mono", "Analogue", "Orbit", "Minimal Depth")
        val selected = prefs.get().clockStyle
        names.forEachIndexed { index, name ->
            val active = index == selected
            val button = text(name, 13f, if (active) backgroundColor else secondary,
                if (active) Typeface.BOLD else Typeface.NORMAL).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), 0, dp(16), 0)
                minHeight = dp(44)
                background = rounded(if (active) ink else Color.rgb(36, 37, 44), 14)
                isFocusable = true
                isClickable = true
                contentDescription = "${name} clock, ${if (active) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setClockStyle(index)
                    refreshClockStyles()
                    preview.invalidate()
                }
            }
            clockStyles.addView(button, LinearLayout.LayoutParams(-2, dp(44)).apply {
                marginEnd = dp(8)
            })
        }
        clockOptionsPanel.visibility = if (selected == 0) View.GONE else View.VISIBLE
    }

    private fun refreshClockPositions() {
        clockPositions.removeAllViews()
        val names = listOf("Upper", "Centre", "Lower")
        val state = prefs.get()
        val selected = if (state.clockCustomPlacement) -1 else state.clockPosition
        names.forEachIndexed { index, name ->
            val active = index == selected
            val button = text(name, 12f, if (active) backgroundColor else secondary,
                if (active) Typeface.BOLD else Typeface.NORMAL).apply {
                gravity = Gravity.CENTER
                background = rounded(if (active) ink else Color.rgb(36, 37, 44), 13)
                isFocusable = true
                isClickable = true
                contentDescription = "${name} clock placement, ${if (active) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setClockPosition(index)
                    refreshClockPositions()
                    preview.invalidate()
                }
            }
            clockPositions.addView(button, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginEnd = dp(7)
            })
        }
    }

    private fun buildStarWindow(root: LinearLayout) {
        starControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        starControls.addView(section("Star Window", "Walk through a fixed field of stars."))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(18), dp(17), dp(16))
        }
        panel.addView(text("WEIGHTLESS EXPLORATION", 10f, secondary, Typeface.BOLD).apply {
            letterSpacing = .10f
            setPadding(0, 0, 0, dp(8))
        })
        panel.addView(text(
            "Slow astronaut-like drift. Your phone becomes a window into a fixed astronomical starfield. No camera needed.",
            12f, secondary
        ).apply { setPadding(0, 0, 0, dp(16)) })

        addSlider(panel, "Movement response", prefs.get().starSensitivity,
            .15f, 1.4f) { value ->
            prefs.setStarSensitivity(value)
            previewTracker.setSensitivity(value)
        }

        panel.addView(text("STAR DENSITY", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .12f
            setPadding(0, dp(13), 0, dp(10))
        })
        densityChoices = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        panel.addView(densityChoices, LinearLayout.LayoutParams(-1, dp(44)))

        panel.addView(View(this).apply { setBackgroundColor(borderColor) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(15) })
        addToggle(panel, "Constellation lines", "Delicate fixed celestial geometry",
            prefs.get().starLines) {
            prefs.setStarLines(it)
            preview.invalidate()
        }
        panel.addView(text("VISUAL ATMOSPHERE", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .12f
            setPadding(0, dp(13), 0, dp(10))
        })
        effectsChoices = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        panel.addView(effectsChoices, LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(text(
            "Survey: real astronomy only. Nebula: luminous cosmic clouds. " +
                "Expedition: atmospheric light, rings and artistic worlds beyond the Solar System.",
            11f, secondary
        ).apply { setPadding(0, dp(10), 0, dp(5)) })

        panel.addView(View(this).apply { setBackgroundColor(borderColor) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(16) })
        addToggle(
            panel,
            "Tap to travel",
            "Off by default · Tap planets or space to warp when enabled",
            prefs.get().starTapTravel
        ) { enabled ->
            prefs.setStarTapTravel(enabled)
            preview.invalidate()
        }

        val recenter = text("Return to the Solar System    ⟲", 14f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(42, 44, 53), 15)
            isClickable = true
            isFocusable = true
            contentDescription = "Return the Star Window camera to the Solar System starting point"
            setOnClickListener {
                previewTracker.recenter()
                prefs.recenterStarWindow()
                preview.invalidate()
                Toast.makeText(this@MainActivity, "Returned to the Solar System", Toast.LENGTH_SHORT).show()
            }
        }
        val warp = text("Warp one light-year    ↗", 14f, backgroundColor, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(ink, 15)
            isClickable = true
            isFocusable = true
            contentDescription = "Travel one light-year in the viewing direction"
            setOnClickListener { triggerStarWarp() }
        }
        panel.addView(warp, LinearLayout.LayoutParams(-1, dp(50)).apply {
            topMargin = dp(16)
        })
        val destinationButton = text("Explore a destination    ✦", 14f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(42, 44, 53), 15)
            isClickable = true
            isFocusable = true
            contentDescription = "Choose the Sun, a planet or a nearby real star to visit"
            setOnClickListener { showDestinations() }
        }
        panel.addView(destinationButton, LinearLayout.LayoutParams(-1, dp(50)).apply {
            topMargin = dp(9)
        })
        panel.addView(recenter, LinearLayout.LayoutParams(-1, dp(50)).apply {
            topMargin = dp(12)
        })

        panel.addView(text("SKY AT YOUR LOCATION", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .12f
            setPadding(0, dp(25), 0, dp(7))
        })
        skyStatus = text("", 12f, secondary)
        panel.addView(skyStatus)
        val locationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val locate = text("Sync sky location", 13f, backgroundColor, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(ink, 14)
            isClickable = true
            isFocusable = true
            contentDescription = "Request location permission and align the sky to where you are"
            setOnClickListener { skyLocation.sync() }
        }
        locationRow.addView(locate, LinearLayout.LayoutParams(0, dp(49), 1.35f))
        skyToggle = text("Disable", 13f, ink, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(42, 44, 53), 14)
            isClickable = true
            isFocusable = true
            contentDescription = "Turn off location-based sky alignment and explore deep space"
            setOnClickListener {
                prefs.setSkyAligned(false)
                refreshSkyUi()
                syncStarTracking()
                preview.invalidate()
            }
        }
        locationRow.addView(skyToggle, LinearLayout.LayoutParams(0, dp(49), 0.8f).apply {
            marginStart = dp(9)
        })
        panel.addView(locationRow)
        panel.addView(text(
            "Location is requested only when you tap Sync. " +
                "The saved coordinates stay on your phone; GPS is not continually polled.",
            11f, subtle
        ).apply { setPadding(0, dp(11), 0, dp(2)) })

        panel.addView(text(
            "When Tap to travel is on, tap a planet or star to approach it, " +
                "or empty space to warp in that direction. When off, only the " +
                "Warp and Explore buttons navigate. Fictional worlds are marked simulated.",
            11f, subtle
        ).apply { setPadding(0, dp(16), 0, 0) })
        starControls.addView(panel)
        root.addView(starControls)
    }

    private fun refreshStarDensity() {
        densityChoices.removeAllViews()
        val selected = prefs.get().starDensity
        listOf("Sparse", "Balanced", "Rich").forEachIndexed { index, name ->
            val active = selected == index
            val item = text(name, 12f, if (active) backgroundColor else secondary,
                if (active) Typeface.BOLD else Typeface.NORMAL).apply {
                gravity = Gravity.CENTER
                background = rounded(if (active) ink else Color.rgb(36, 37, 44), 13)
                isClickable = true
                isFocusable = true
                contentDescription = "${name} star density, ${if (active) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setStarDensity(index)
                    refreshStarDensity()
                    preview.invalidate()
                }
            }
            densityChoices.addView(item, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginEnd = dp(7)
            })
        }
    }

    private fun refreshStarEffects() {
        effectsChoices.removeAllViews()
        val selected = prefs.get().starEffects
        listOf("Survey", "Nebula", "Expedition").forEachIndexed { index, title ->
            val active = index == selected
            val chip = text(title, 12f, if (active) backgroundColor else secondary,
                if (active) Typeface.BOLD else Typeface.NORMAL).apply {
                gravity = Gravity.CENTER
                background = rounded(if (active) ink else Color.rgb(36, 37, 44), 13)
                isClickable = true
                isFocusable = true
                contentDescription = "$title space atmosphere, ${if (active) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setStarEffects(index)
                    refreshStarEffects()
                    preview.invalidate()
                }
            }
            effectsChoices.addView(chip, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginEnd = dp(7)
            })
        }
    }

    private fun refreshSkyUi() {
        if (!::skyStatus.isInitialized) return
        val state = prefs.get()
        skyStatus.text = if (state.skyFixTime == 0L) {
            "Exploration mode  ·  Location not shared"
        } else {
            val lat = kotlin.math.abs(state.skyLatitude)
            val lon = kotlin.math.abs(state.skyLongitude)
            val latitude = String.format(Locale.US, "%.2f°%s", lat, if (state.skyLatitude < 0) "S" else "N")
            val longitude = String.format(Locale.US, "%.2f°%s", lon, if (state.skyLongitude < 0) "W" else "E")
            val aligned = if (state.skyAligned) "Local sky active" else "Saved · Exploration mode"
            "$aligned  ·  $latitude / $longitude"
        }
        skyToggle.visibility = if (state.skyAligned) View.VISIBLE else View.GONE
    }

    private fun showDestinations() {
        val names = arrayOf("Sun", "Mercury", "Venus", "Earth", "Mars",
            "Jupiter", "Saturn", "Uranus", "Neptune", "Sirius", "Rigil Kentaurus",
            "Vega", "Arcturus")
        android.app.AlertDialog.Builder(this)
            .setTitle("Navigate to…")
            .setItems(names) { _, index ->
                val destination = SpaceNavigation.destinationForName(
                    names[index], AstronomyCatalog.stars(this)
                )
                if (destination != null) {
                    if (prefs.get().skyAligned) prefs.setSkyAligned(false)
                    refreshSkyUi()
                    previewTracker.configureSky(prefs.get())
                    previewTracker.flyTo(destination)
                    prefs.requestDestination(destination.name)
                    preview.invalidate()
                    Toast.makeText(this, "Approaching ${destination.name}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Catalog coordinates unavailable", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun triggerStarWarp() {
        // The GPS-aligned sky is meaningful on Earth. A hyperspace jump
        // explicitly switches to deep-space exploration.
        if (prefs.get().skyAligned) {
            prefs.setSkyAligned(false)
            refreshSkyUi()
        }
        previewTracker.configureSky(prefs.get())
        previewTracker.warpForward()
        // The wallpaper process has an independent tracker. Notify it too:
        // the former v0.5 only warped the in-app preview.
        prefs.requestWarp()
        preview.invalidate()
    }

    private fun syncStarTracking() {
        if (prefs.get().preset == StarWindowRenderer.SCENE_INDEX &&
            ::preview.isInitialized && preview.running) {
            previewTracker.configureSky(prefs.get())
            previewTracker.start(prefs.get().starSensitivity)
        } else {
            previewTracker.stop()
        }
    }

    private fun syncMotionTracking() {
        val state = prefs.get()
        if (::preview.isInitialized && preview.running &&
            state.preset != StarWindowRenderer.SCENE_INDEX && state.gyroMode != 0) {
            previewGyro.start()
        } else {
            previewGyro.stop()
        }
    }

    private fun buildMotion(root: LinearLayout) {
        root.addView(section("Motion", "Visible movement, adjustable without sacrificing calm."))
        effectPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(16), dp(17), dp(12))
        }
        addSlider(effectPanel, "Movement strength", prefs.get().intensity,
            min = .35f, max = 2.3f, prefs::setIntensity)
        addSlider(effectPanel, "Motion speed", prefs.get().speed,
            min = .25f, max = 2.0f, prefs::setSpeed)
        effectPanel.addView(text(
            "Landscape animation continues even when the phone is resting. " +
                "Strength adjusts displacement; speed controls timing.",
            12f, secondary
        ).apply { setPadding(0, dp(4), 0, dp(4)) })
        root.addView(effectPanel)
        gyroPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(15), dp(17), dp(13))
        }
        gyroPanel.addView(text("OPTIONAL PARALLAX", 10f, subtle, Typeface.BOLD).apply {
            letterSpacing = .14f
            setPadding(0, 0, 0, dp(12))
        })
        gyroModes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        gyroPanel.addView(gyroModes, LinearLayout.LayoutParams(-1, dp(44)))
        gyroPanel.addView(text(
            "Parallax is separate from animation. Your landscapes still move when gyroscope is off.",
            12f, secondary
        ).apply { setPadding(0, dp(13), 0, dp(3)) })
        addSlider(gyroPanel, "Gyro intensity", prefs.get().gyroStrength,
            min = .5f, max = 1.8f, prefs::setGyroStrength)
        mountainDepthPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(gyroPanel, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12)
        })
    }

    private fun refreshShaderQuality() {
        if (!::qualityModes.isInitialized) return
        qualityModes.removeAllViews()
        val selectedQuality = prefs.get().shaderQuality
        listOf("Efficient", "Balanced", "Cinematic").forEachIndexed { index, name ->
            val selected = index == selectedQuality
            val chip = text(name, 11f,
                if (selected) backgroundColor else secondary,
                if (selected) Typeface.BOLD else Typeface.NORMAL
            ).apply {
                gravity = Gravity.CENTER
                background = rounded(if (selected) ink else Color.rgb(37, 38, 45), 11)
                isFocusable = true
                isClickable = true
                contentDescription = "$name shader quality, ${if (selected) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setShaderQuality(index)
                    refreshShaderQuality()
                    preview.invalidate()
                }
            }
            qualityModes.addView(chip, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginEnd = dp(if (index < 2) 6 else 0)
            })
        }
    }

    private fun refreshGyroModes() {
        if (!::gyroModes.isInitialized) return
        gyroModes.removeAllViews()
        val names = listOf("Off", "Soft", "Dynamic", "Space")
        val current = prefs.get().gyroMode
        names.forEachIndexed { index, label ->
            val selected = index == current
            val chip = text(label, 12f,
                if (selected) backgroundColor else secondary,
                if (selected) Typeface.BOLD else Typeface.NORMAL).apply {
                gravity = Gravity.CENTER
                background = rounded(
                    if (selected) ink else Color.rgb(37, 38, 45), 12
                )
                isFocusable = true
                isClickable = true
                contentDescription = "Gyro $label, ${if (selected) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setGyroMode(index)
                    refreshGyroModes()
                    syncMotionTracking()
                    preview.invalidate()
                }
            }
            gyroModes.addView(chip, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginEnd = dp(if (index < 3) 5 else 0)
            })
        }
    }

    private fun buildBehavior(root: LinearLayout) {
        root.addView(section("Preferences", "Everything else, kept simple."))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 22, borderColor)
            setPadding(dp(17), dp(6), dp(17), dp(14))
        }
        // Source photographs are passive wallpapers; no tap-to-warp gesture
        // is enabled for photo mode, even if a previous procedural preset
        // stored touch interaction = true.
        panel.addView(View(this).apply { setBackgroundColor(borderColor) }, LinearLayout.LayoutParams(-1, dp(1)))
        addToggle(panel, "Fluid touch gestures", "Allow recorded finger motions to trigger fluid effects when delivered by One UI", prefs.get().touch) {
            prefs.setTouch(it)
        }
        addToggle(panel, "Home-screen swipe", "Horizontal parallax when changing launcher pages", prefs.get().parallax) {
            prefs.setParallax(it)
        }

        val perfRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        perfRow.addView(text("Frame rate", 13f, ink, Typeface.BOLD), LinearLayout.LayoutParams(0, -2, 1f))
        frameRates = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        perfRow.addView(frameRates)
        panel.addView(View(this).apply { setBackgroundColor(borderColor) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(7) })
        panel.addView(perfRow)
        panel.addView(text("Enable notification ripples  ↗", 13f, ink, Typeface.BOLD).apply {
            setPadding(0, dp(22), 0, dp(7))
            isClickable = true
            isFocusable = true
            contentDescription = "Open Android notification access settings. Optional for Notification Ripple and Signal Wings."
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        panel.addView(text(
            "Animations simulate weather and motion locally. Existing space, clock and colour controls remain available.",
            12f, secondary
        ))
        root.addView(panel)
    }

    private fun buildFooter(root: LinearLayout) {
        root.addView(text("Six flowing environments · Star Window · Saved colours.", 12f, subtle).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        })
    }

    private fun buildApplyBar(root: LinearLayout) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(7), 0, dp(1))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(22, 23, 27), backgroundColor)
            )
        }
        val apply = text("Apply wallpaper", 15f, backgroundColor, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minHeight = dp(54)
            background = rounded(ink, 18)
            isClickable = true
            isFocusable = true
            contentDescription = "Preview and apply HALYN Motion using the Android wallpaper picker"
            setOnClickListener { openWallpaperPicker() }
        }
        bar.addView(apply, LinearLayout.LayoutParams(-1, dp(54)))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
    }

    private fun refreshScene() {
        val selected = prefs.get().preset
        if (::depthToggle.isInitialized) {
            val available = DepthLayerStore(applicationContext).available()
            val active = prefs.get().depthEnabled && available
            if (depthToggle.isChecked != active) depthToggle.isChecked = active
        }
        if (::fourColorSwatches.isInitialized) refreshFourColors()
        val source = prefs.raw.getString("online_source", null)
        val ownPhoto = PhotoWallpaperStore(this).available()
        if (::photoSettings.isInitialized) {
            photoSettings.visibility = if (selected == PhotoWallpaperStore.SCENE_INDEX && ownPhoto) View.VISIBLE else View.GONE
            photoButton.visibility = if (selected != PhotoWallpaperStore.SCENE_INDEX && ownPhoto) View.VISIBLE else View.GONE
            if (!importingPhoto) importButton.text = if (ownPhoto) "Change photo" else "Choose photo"
        }
        activeSceneName.text = when {
            selected == PhotoWallpaperStore.SCENE_INDEX && ownPhoto ->
                prefs.raw.getString("online_title", "My wallpaper") ?: "My wallpaper"
            selected == PhotoWallpaperStore.SCENE_INDEX -> "No photo selected"
            else -> HalynRenderer.PRESETS.getOrElse(selected) { "HALYN Original" }
        }
        if (::activeMechanicDescription.isInitialized) {
            activeMechanicDescription.text =
                FluidMotionRenderer.description(selected)
                    ?: CalmSlateRenderer.description(selected)
                    ?: SmoothWallpaperRenderer.mechanicDescription(selected)
                    ?: MaterialXRenderer.description(selected)
                    ?: GlassOrbitCollectionRenderer.description(selected)
                    ?: AuraCyberRenderer.description(selected)
                    ?: (if (selected == MinimalArchitectureRenderer.SCENE_INDEX)
                        MinimalArchitectureRenderer.DESCRIPTION else null)
                    ?: (if (selected == BubbleGardenRenderer.SCENE_INDEX)
                        BubbleGardenRenderer.DESCRIPTION else null)
                    ?: when {
                        selected != PhotoWallpaperStore.SCENE_INDEX -> "Built-in live wallpaper"
                        ownPhoto -> "Photo wallpaper"
                        else -> "Choose a photo or a built-in live wallpaper below."
                    }
        }
        if (::onlineCredit.isInitialized) {
            onlineCredit.visibility =
                if (selected == PhotoWallpaperStore.SCENE_INDEX && !source.isNullOrBlank())
                    View.VISIBLE else View.GONE
            onlineCredit.text = "Source & credits  ↗\n" +
                (prefs.raw.getString("online_artist", "") ?: "") + " · " +
                (prefs.raw.getString("online_license", "") ?: "") + "\n" +
                (prefs.raw.getString("online_resolution", "") ?: "")
        }
        refreshOriginalCards()
        refreshQuickControls()
        if (::auraCyberControls.isInitialized) {
            auraCyberControls.visibility = if (AuraCyberRenderer.isAuraCyber(selected))
                View.VISIBLE else View.GONE
        }
        if (::effectPanel.isInitialized) {
            effectPanel.visibility = if (FluidMotionRenderer.isFluid(selected)) View.VISIBLE else View.GONE
        }
        if (::starControls.isInitialized) starControls.visibility =
            if (selected == StarWindowRenderer.SCENE_INDEX) View.VISIBLE else View.GONE
        if (::gyroPanel.isInitialized) {
            gyroPanel.visibility =
                if (selected == StarWindowRenderer.SCENE_INDEX) View.GONE else View.VISIBLE
            mountainDepthPanel.visibility = View.GONE
        }
    }

    private fun refreshPalette() {
        palettes.removeAllViews()
        val state = prefs.get()
        val colors = HalynRenderer.PALETTE_COLORS.toList() + state.customColor
        colors.forEachIndexed { index, color ->
            val selected = index == state.palette
            val tap = FrameLayout(this).apply {
                isClickable = true
                isFocusable = true
                contentDescription = if (index == 5) {
                    "Custom colour, ${hex(color)}, ${if (selected) "selected" else "not selected"}"
                } else {
                    "${HalynRenderer.PALETTES[index]}, ${if (selected) "selected" else "not selected"}"
                }
                setOnClickListener {
                    prefs.setPalette(index)
                    refreshPalette()
                    refreshScene()
                    preview.invalidate()
                }
            }
            val outline = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(if (selected) 2 else 1), if (selected) ink else borderColor)
                }
            }
            val center = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                }
            }
            tap.addView(outline, FrameLayout.LayoutParams(dp(43), dp(43), Gravity.CENTER))
            tap.addView(center, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
            palettes.addView(tap, LinearLayout.LayoutParams(0, dp(52), 1f))
        }
        val currentColor = colors[state.palette]
        val name = if (state.palette == 5) "Custom" else HalynRenderer.PALETTES[state.palette]
        activeColourName.text = "${name}  ·  ${hex(currentColor)}"
    }

    private fun openColourEditor() {
        val state = prefs.get()
        val current = if (state.palette == 5) state.customColor
            else HalynRenderer.PALETTE_COLORS[state.palette]
        ColorPickerDialog(this, current) { selected ->
            prefs.setCustomColor(selected)
            refreshPalette()
            refreshScene()
            preview.invalidate()
        }.show()
    }

    private fun refreshFourColors() {
        if (!::fourColorSwatches.isInitialized) return
        val state = prefs.get()
        fourColorToggle.isChecked = state.fourColorsEnabled
        fourColorSwatches.removeAllViews()
        val slots = arrayOf("First", "Second", "Third", "Fourth")
        for (index in 0..3) {
            val color = QuadColorSystem.color(state, index)
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = "${slots[index]} colour ${hex(color)}. Edit colour."
                setOnClickListener {
                    ColorPickerDialog(this@MainActivity, color) { chosen ->
                        prefs.setFourColor(index, chosen)
                        refreshFourColors()
                        preview.invalidate()
                        // Selection cards are static views; repaint to reflect new colours.
                        originalCards.forEach { (_, card) ->
                            (card.getChildAt(0) as? View)?.invalidate()
                        }
                    }.show()
                }
            }
            val disc = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(2), if (state.fourColorsEnabled) ink else borderColor)
                }
            }
            cell.addView(disc, LinearLayout.LayoutParams(dp(35), dp(35)))
            cell.addView(text("${index+1} · ${hex(color)}", 10f, secondary).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            }, LinearLayout.LayoutParams(-1, dp(23)))
            fourColorSwatches.addView(cell, LinearLayout.LayoutParams(0, dp(64), 1f))
        }
    }

    private fun refreshFps() {
        frameRates.removeAllViews()
        val selected = prefs.get().fps
        listOf(30, 45, 60).forEach { fps ->
            val active = fps == selected
            val choice = text("$fps", 12f, if (active) backgroundColor else secondary,
                if (active) Typeface.BOLD else Typeface.NORMAL).apply {
                gravity = Gravity.CENTER
                background = rounded(if (active) ink else Color.rgb(37, 38, 45), 11)
                isClickable = true
                isFocusable = true
                contentDescription = "$fps frames per second, ${if (active) "selected" else "not selected"}"
                setOnClickListener {
                    prefs.setFps(fps)
                    refreshFps()
                }
            }
            frameRates.addView(choice, LinearLayout.LayoutParams(dp(47), dp(39)).apply {
                marginStart = dp(5)
            })
        }
    }

    private fun addSlider(
        parent: LinearLayout, name: String, current: Float,
        min: Float, max: Float, onValue: (Float) -> Unit
    ) {
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        title.addView(text(name, 14f, ink, Typeface.BOLD), LinearLayout.LayoutParams(0, -2, 1f))
        val amount = text(String.format(Locale.US, "%.2f×", current), 12f, secondary)
        title.addView(amount)
        parent.addView(title)

        val slider = SeekBar(this).apply {
            this.max = 100
            progress = (((current - min) / (max - min)) * 100f).roundToInt().coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(ink)
            thumbTintList = ColorStateList.valueOf(ink)
            progressBackgroundTintList = ColorStateList.valueOf(Color.rgb(71, 72, 79))
            contentDescription = name
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val value = min + (max - min) * progress / 100f
                    amount.text = String.format(Locale.US, "%.2f×", value)
                    onValue(value)
                    preview.invalidate()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        parent.addView(slider, LinearLayout.LayoutParams(-1, dp(49)))
    }

    private fun addToggle(
        parent: LinearLayout, name: String, caption: String,
        checked: Boolean, onValue: (Boolean) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(71)
        }
        val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(text(name, 14f, ink, Typeface.BOLD))
        copy.addView(text(caption, 12f, secondary).apply {
            setPadding(0, dp(5), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Switch(this).apply {
            isChecked = checked
            contentDescription = name
            thumbTintList = ColorStateList.valueOf(ink)
            trackTintList = ColorStateList.valueOf(Color.rgb(72, 73, 80))
            setOnCheckedChangeListener { _, isChecked -> onValue(isChecked) }
        })
        parent.addView(row)
    }

    private fun section(title: String, subtitle: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(25), 0, dp(14))
            addView(text(title, 19f, ink, Typeface.BOLD).apply {
                letterSpacing = -.01f
            })
            addView(text(subtitle, 12f, secondary).apply {
                setPadding(0, dp(3), 0, 0)
            })
        }

    private fun openWallpaperPicker() {
        if (importingPhoto) {
            Toast.makeText(this, "Wait for the photo to finish importing.", Toast.LENGTH_SHORT).show()
            return
        }
        if (prefs.get().preset == PhotoWallpaperStore.SCENE_INDEX && !PhotoWallpaperStore(this).available()) {
            showPreviewOnly(false)
            selectLayer("background")
            Toast.makeText(this, "Choose a photo or pick a built-in live wallpaper.", Toast.LENGTH_LONG).show()
            return
        }
        if (prefs.raw.getBoolean(GlassDock.ENABLED, false)) {
            AlertDialog.Builder(this)
                .setTitle("Apply to Home screen only")
                .setMessage("In Android’s wallpaper picker, choose Home screen. The dock is hidden if you choose Home and Lock together. If Samsung doesn’t offer Home only, set a separate Lock screen wallpaper first.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open wallpaper picker") { _, _ -> launchWallpaperPicker() }
                .show()
        } else {
            launchWallpaperPicker()
        }
    }

    private fun launchWallpaperPicker() {
        val component = ComponentName(this, HalynWallpaperService::class.java)
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            })
        } catch (_: Exception) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (_: Exception) {
                Toast.makeText(this, "Find HALYN in Android’s live wallpaper settings.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDockStatus()
        if (::preview.isInitialized) preview.running = true
        syncStarTracking()
        syncMotionTracking()
        if (awaitingWidgetOverlayPermission) {
            if (Settings.canDrawOverlays(this)) {
                launchHomeWidgetEditor()
            } else {
                awaitingWidgetOverlayPermission = false
            }
        }
        if (awaitingClockOverlayPermission) {
            if (Settings.canDrawOverlays(this)) launchClockPlacement()
            else {
                awaitingClockOverlayPermission = false
                if (::clockPlacementToggle.isInitialized) clockPlacementToggle.isChecked = false
            }
        } else if (::clockPlacementToggle.isInitialized) {
            clockPlacementToggle.isChecked = false
        }
    }

    override fun onPause() {
        if (::preview.isInitialized) preview.running = false
        previewTracker.stop()
        previewGyro.stop()
        skyLocation.cancel()
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        skyLocation.handlePermissionResult(requestCode)
    }

    companion object {
        private const val REQUEST_CLOCK_FONT = 6208
        private const val REQUEST_WALLPAPER_IMAGE = 6209
        private const val REQUEST_DEPTH_LAYER = 6210
        private const val REQUEST_STUDIO_IMAGE = 6211
    }

    override fun onDestroy() {
        if (::onlineGallery.isInitialized) onlineGallery.close()
        skyLocation.cancel()
        super.onDestroy()
    }

    private fun text(value: String, size: Float, color: Int, weight: Int = Typeface.NORMAL): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = Typeface.create("sans-serif", weight)
            includeFontPadding = true
        }

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun hex(color: Int): String = String.format(Locale.US, "#%06X", color and 0x00FFFFFF)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private inner class SceneTilePreview(private val sceneIndex: Int) : View(this@MainActivity) {
        private val renderer get() = originalTileRenderer
        private val animationStart = SystemClock.uptimeMillis()
        private val animated = FluidMotionRenderer.isFluid(sceneIndex) ||
            sceneIndex == MinimalArchitectureRenderer.SCENE_INDEX ||
            MaterialXRenderer.isMaterial(sceneIndex) ||
            GlassOrbitCollectionRenderer.isGlassOrbit(sceneIndex) ||
            AuraCyberRenderer.isAuraCyber(sceneIndex) ||
            sceneIndex == BubbleGardenRenderer.SCENE_INDEX

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val state = prefs.getForPreset(sceneIndex).copy(clockStyle = 0, shaderQuality = 0)
            val seconds = if (animated) {
                (SystemClock.uptimeMillis() - animationStart) / 1000f +
                    sceneIndex * .37f
            } else {
                7f + sceneIndex * 1.7f
            }
            renderer.draw(canvas, state, seconds)
            // Mountain cards previously omitted their foreground entirely.
            renderer.drawForeground(canvas, state)
            // Gallery animations are intentionally capped to ~12fps and only
            // scheduled while visible to avoid 18 hidden animations consuming
            // battery or UI thread time on the Galaxy A56.
            if (animated && isShown && hasWindowFocus()) {
                val visibleBounds = android.graphics.Rect()
                if (getGlobalVisibleRect(visibleBounds) &&
                    visibleBounds.width() > 0 && visibleBounds.height() > 0) {
                    postInvalidateDelayed(84L)
                }
            }
        }
    }

    private inner class LivePreview : View(this@MainActivity) {
        private val glassDock = GlassDockRenderer()
        private val glassBounds = RectF()
        private val imageRenderer = StudioImageRenderer(imageStore)
        private val visibleBounds = android.graphics.Rect()
        private val renderer = HalynRenderer(this@MainActivity)
        private val clockRenderer = ClockOverlayRenderer(this@MainActivity)
        private val widgetRenderer = WallpaperWidgetRenderer(this@MainActivity)
        private val startTime = SystemClock.uptimeMillis()
        private val fluidStroke = FluidStroke()
        private val customGestures by lazy { FluidGestures(this@MainActivity) }
        fun triggerFluidEffect(action: Int, x: Float, y: Float) {
            renderer.triggerFluidGesture(action, x, y)
            invalidate()
        }
        private var touchX = .5f
        private var touchY = .5f
        private var pointerDownMs = 0L
        private var pointerDownX = 0f
        private var pointerDownY = 0f
        var running: Boolean = false
            set(value) {
                field = value
                if (value) postInvalidateOnAnimation()
            }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val state = prefs.get()
            val tilt = if (state.preset == StarWindowRenderer.SCENE_INDEX) {
                ParallaxPose()
            } else {
                previewGyro.pose(state)
            }
            glassBounds.set(0f, 0f, width.toFloat(), height.toFloat())
            val dockMode = glassDock.draw(canvas, glassBounds.takeIf { prefs.raw.getBoolean(GlassDock.ENABLED, false) },
                prefs.raw.getInt(GlassDock.WIDTH, 86), prefs.raw.getInt(GlassDock.GAP, GlassDock.DEFAULT_GAP),
                prefs.raw.getInt(GlassDock.LENS, 60), material = GlassDock.readMaterial(prefs.raw)) { sceneCanvas ->
                renderer.draw(
                    sceneCanvas, state,
                    (SystemClock.uptimeMillis() - startTime) / 1000f,
                    touchX, touchY,
                    starPose = if (state.preset == StarWindowRenderer.SCENE_INDEX) previewTracker.pose() else null,
                    gyro = tilt,
                    touchForce = if (state.touch && pointerDownMs > 0L)
                        (1f - (SystemClock.uptimeMillis() - pointerDownMs) / 2400f).coerceIn(0f, 1f)
                    else 0f,
                    reactions = previewSignals.sample()
                )
                if (widgetRenderer.active()) {
                    widgetRenderer.draw(sceneCanvas, state, overrideItems = stagedWidgets)
                } else {
                    clockRenderer.draw(sceneCanvas, state)
                }
                renderer.drawForeground(sceneCanvas, state, tilt)
                val pending = inFlightImage
                imageRenderer.draw(sceneCanvas, glassBounds,
                    if (pending == null) images else images.map { if (it.id == pending.id) pending else it })
            }
            if (dockMode != previewDockMode) {
                previewDockMode = dockMode
                post {
                    refreshDockDrawLabel()
                    if (selectedLayer == "dock") refreshQuickControls()
                }
            }
            if (running && getLocalVisibleRect(visibleBounds)) {
                // A motionless photo without a clock needs no redraw loop;
                // with a clock, repaint only when the displayed second changes.
                val photoStill = state.preset == PhotoWallpaperStore.SCENE_INDEX &&
                    state.gyroMode == 0
                if (!photoStill) {
                    postInvalidateDelayed(1000L / state.fps)
                } else {
                    widgetRenderer.refreshIntervalMillis(state.clockStyle)?.let { interval ->
                        postInvalidateDelayed(StaticWallpaperRefresh.delayMillis(System.currentTimeMillis(), interval))
                    }
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            // Do not intercept taps or scrolling in the Star Window preview
            // when the user prefers a passive live wallpaper.
            val state = prefs.get()
            if ((state.preset == StarWindowRenderer.SCENE_INDEX && !state.starTapTravel) ||
                (state.preset != StarWindowRenderer.SCENE_INDEX && !state.touch)) {
                return false
            }
            if (FluidMotionRenderer.isFluid(state.preset)) {
                if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                    for (i in 0 until event.historySize) {
                        fluidStroke.handle(MotionEvent.ACTION_MOVE,
                            event.getHistoricalX(i) / width.coerceAtLeast(1),
                            event.getHistoricalY(i) / height.coerceAtLeast(1))
                    }
                }
                val complete = fluidStroke.handle(event.actionMasked,
                    event.x / width.coerceAtLeast(1),
                    event.y / height.coerceAtLeast(1))
                if (complete) {
                    val matched = customGestures.match(fluidStroke.points())
                    if (matched != null) {
                        renderer.triggerFluidGesture(matched.action,
                            event.x / width.coerceAtLeast(1),
                            event.y / height.coerceAtLeast(1))
                        Toast.makeText(this@MainActivity,
                            matched.name + " · " + FluidGestures.ACTIONS[matched.action],
                            Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (state.preset == BubbleGardenRenderer.SCENE_INDEX) {
                renderer.onBubbleTouch(
                    event.actionMasked,
                    (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f),
                    (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                )
            }
            if (AuraCyberRenderer.isAuraCyber(state.preset)) {
                renderer.onAuraCyberTouch(
                    event.actionMasked, event.x, event.y, event.eventTime,
                    width.toFloat(), height.toFloat(),
                    resources.displayMetrics.density, state.strikeSensitivity
                )
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerDownMs = SystemClock.uptimeMillis()
                    pointerDownX = event.x
                    pointerDownY = event.y
                    touchX = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    touchY = (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    touchX = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    touchY = (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (prefs.get().preset == StarWindowRenderer.SCENE_INDEX &&
                        SystemClock.uptimeMillis() - pointerDownMs <= 330L &&
                        kotlin.math.abs(event.x - pointerDownX) < dp(24) &&
                        kotlin.math.abs(event.y - pointerDownY) < dp(24)) {
                        if (prefs.get().skyAligned) prefs.setSkyAligned(false)
                        refreshSkyUi()
                        previewTracker.configureSky(prefs.get())
                        val pose = previewTracker.pose()
                        val destination = SpaceNavigation.pick(
                            pose, event.x, event.y, width.toFloat(), height.toFloat(),
                            AstronomyCatalog.stars(this@MainActivity)
                        )
                        if (destination != null) {
                            previewTracker.flyTo(destination)
                            prefs.requestDestination(destination.name)
                        } else {
                            val nx = event.x / width.coerceAtLeast(1)
                            val ny = event.y / height.coerceAtLeast(1)
                            val aspect = width.toFloat() / height.coerceAtLeast(1)
                            previewTracker.warpToward(nx, ny, aspect)
                            prefs.requestWarpToward(nx, ny, aspect)
                        }
                    }
                    performClick()
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> return true
            }
            return super.onTouchEvent(event)
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }
}
