package com.memelab.editor

import android.content.ContentValues
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private lateinit var editor: MemeCanvasView
    private lateinit var brushSizeLabel: TextView
    private lateinit var captionSheet: LinearLayout
    private lateinit var layersSheet: LinearLayout
    private lateinit var imageActionStrip: LinearLayout
    private val toolButtons = mutableMapOf<EditorTool, Button>()
    private val swatchViews = mutableListOf<Pair<Int, View>>()

    private val palette = intArrayOf(
        Color.WHITE,
        Color.BLACK,
        Color.parseColor("#FF3B30"),
        Color.parseColor("#FFCC00"),
        Color.parseColor("#34C759"),
        Color.parseColor("#00C7BE"),
        Color.parseColor("#0A84FF"),
        Color.parseColor("#FF2D55"),
        Color.parseColor("#FF9500"),
        Color.parseColor("#AF52DE")
    )

    private var selectedColor = Color.parseColor("#FF3B30")
    private var selectedTool = EditorTool.MOVE

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try {
                contentResolver.openInputStream(it)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap != null) {
                        editor.addImage(bitmap)
                        selectTool(EditorTool.MOVE)
                        refreshLayersSheet()
                    } else {
                        Toast.makeText(this, "Couldn't decode that image", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Couldn't open that image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bgDark = Color.parseColor("#0F1117")
        val surfaceDark = Color.parseColor("#181B24")
        val stageDark = Color.parseColor("#232734")
        val accentPurple = Color.parseColor("#7C3AED")

        window.statusBarColor = bgDark
        window.navigationBarColor = surfaceDark

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Top Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bgDark)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }

        val title = TextView(this).apply {
            text = "MemeLab"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(pillButton("Undo", Color.parseColor("#262B3A")) {
            editor.undo()
            refreshLayersSheet()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(6)
            }
        })
        header.addView(pillButton("Redo", Color.parseColor("#262B3A")) {
            editor.redo()
            refreshLayersSheet()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(8)
            }
        })
        header.addView(pillButton("Export", accentPurple) { exportImage() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36))
        })
        root.addView(header)

        // Canvas Stage + Quick Image Strip + Layers Sheet + Caption Sheet
        editor = MemeCanvasView(this).apply {
            setColor(selectedColor)
            setTool(selectedTool)
            onCaptionTap = { index, currentText, currentColor, currentScale ->
                openCaptionSheet(
                    editingIndex = index,
                    initialText = currentText,
                    initialColor = currentColor,
                    initialScale = currentScale
                )
            }
            onActiveImageChanged = { hasSelectedImage ->
                imageActionStrip.visibility = if (hasSelectedImage) View.VISIBLE else View.GONE
            }
            onElementsMutated = {
                refreshLayersSheet()
            }
            onColorSampled = { sampledColor, finishedPicking ->
                applySelectedColor(sampledColor)
                if (finishedPicking) {
                    selectTool(EditorTool.BRUSH)
                }
            }
        }

        val canvasCard = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.WHITE)
            }
            clipToOutline = true
            addView(editor, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        imageActionStrip = buildImageQuickStrip()

        layersSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(12).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#141822"))
                setStroke(dp(1), Color.parseColor("#2E3548"))
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        captionSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(14).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#141822"))
                setStroke(dp(1), Color.parseColor("#2E3548"))
            }
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        val stage = FrameLayout(this).apply {
            setBackgroundColor(stageDark)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(canvasCard, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(imageActionStrip, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = dp(8)
            })
            addView(layersSheet, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                setMargins(dp(8), dp(8), dp(8), dp(8))
            })
            addView(captionSheet, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                setMargins(dp(8), dp(8), dp(8), dp(8))
            })
        }
        root.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom Controls Panel
        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surfaceDark)
            setPadding(0, dp(10), 0, dp(12))
        }

        // Brush / Eraser Size Row
        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), dp(6))
        }

        brushSizeLabel = TextView(this).apply {
            text = "Size: 18px"
            textSize = 12f
            setTextColor(Color.parseColor("#C5CCE0"))
        }
        sizeRow.addView(brushSizeLabel, LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT))

        val seekBar = SeekBar(this).apply {
            max = 88
            progress = 16
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val px = p + 2
                    brushSizeLabel.text = "Size: ${px}px"
                    editor.setBrushSize(px.toFloat())
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        sizeRow.addView(seekBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottomPanel.addView(sizeRow)

        // Color Swatches Row (no Picker button)
        val colorScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(14), dp(2), dp(14), dp(8))
            clipToPadding = false
        }
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        palette.forEach { hexColor ->
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    applySelectedColor(hexColor)
                }
            }
            swatchViews.add(hexColor to swatch)
            colorRow.addView(swatch)
        }
        refreshSwatchSelection()
        colorScroll.addView(colorRow)
        bottomPanel.addView(colorScroll)

        // Single-Row Scrollable Tool Dock
        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(12), dp(2), dp(12), dp(4))
            clipToPadding = false
        }
        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        toolRow.addView(toolActionButton("Layers", null) {
            toggleLayersSheet()
        })
        toolRow.addView(toolActionButton("Image", R.drawable.ic_add_photo_plus) {
            imagePicker.launch("image/*")
        })
        toolRow.addView(toolActionButton("Text", R.drawable.ic_text) {
            layersSheet.visibility = View.GONE
            openCaptionSheet(
                editingIndex = null,
                initialText = "",
                initialColor = selectedColor,
                initialScale = 1.0f
            )
        })

        val modeButtons = listOf(
            Triple(EditorTool.MOVE, "Move", null),
            Triple(EditorTool.BRUSH, "Brush", R.drawable.ic_brush),
            Triple(EditorTool.ERASER, "Eraser", R.drawable.ic_eraser),
            Triple(EditorTool.EYEDROPPER, "Eyedropper", null)
        )
        modeButtons.forEach { (mode, label, iconRes) ->
            val btn = toolActionButton(label, iconRes) {
                selectTool(mode)
            }
            toolButtons[mode] = btn
            toolRow.addView(btn)
        }

        toolRow.addView(toolActionButton("Clear", R.drawable.ic_clear) {
            editor.clearArtwork()
            refreshLayersSheet()
        })
        toolScroll.addView(toolRow)
        bottomPanel.addView(toolScroll)

        root.addView(bottomPanel)
        setContentView(root)

        applySelectedColor(selectedColor)
        selectTool(EditorTool.MOVE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val sysBars = insets.getInsets(WindowInsets.Type.systemBars())
                header.setPadding(dp(16), dp(10) + sysBars.top, dp(16), dp(10))
                bottomPanel.setPadding(0, dp(10), 0, dp(12) + sysBars.bottom)
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { _, insets ->
                @Suppress("DEPRECATION")
                val topInset = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                val bottomInset = insets.systemWindowInsetBottom
                header.setPadding(dp(16), dp(10) + topInset, dp(16), dp(10))
                bottomPanel.setPadding(0, dp(10), 0, dp(12) + bottomInset)
                insets
            }
        }
    }

    private fun toggleLayersSheet() {
        captionSheet.visibility = View.GONE
        if (layersSheet.visibility == View.VISIBLE) {
            layersSheet.visibility = View.GONE
        } else {
            refreshLayersSheet()
            layersSheet.visibility = View.VISIBLE
        }
    }

    private fun refreshLayersSheet() {
        if (!::layersSheet.isInitialized || layersSheet.visibility != View.VISIBLE) return
        layersSheet.removeAllViews()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        headerRow.addView(TextView(this).apply {
            text = "Layers"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        headerRow.addView(Button(this).apply {
            text = "+ Photo"
            textSize = 11f
            isAllCaps = false
            maxLines = 1
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(dp(10), 0, dp(10), 0)
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#7C3AED"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { imagePicker.launch("image/*") }
        })

        headerRow.addView(Button(this).apply {
            text = "Done"
            textSize = 11f
            isAllCaps = false
            maxLines = 1
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(dp(10), 0, dp(10), 0)
            setTextColor(Color.parseColor("#C5CCE0"))
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#242938"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30))
            setOnClickListener { layersSheet.visibility = View.GONE }
        })
        layersSheet.addView(headerRow)

        val summaries = editor.getLayerSummaries()
        val activeIdx = editor.getActiveLayerIndex()

        if (summaries.isEmpty()) {
            layersSheet.addView(TextView(this).apply {
                text = "No layers yet. Tap + Photo or Text to start."
                textSize = 12f
                setTextColor(Color.parseColor("#8D96B2"))
                setPadding(0, dp(6), 0, dp(6))
            })
            return
        }

        // Layer stack pills (topmost layer shown first, like Picsart)
        val layerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val layerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        summaries.asReversed().forEach { info ->
            val isSelected = info.index == activeIdx
            layerRow.addView(Button(this).apply {
                text = info.label
                textSize = 11f
                isAllCaps = false
                maxLines = 1
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(dp(10), 0, dp(10), 0)
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(
                    if (isSelected) Color.parseColor("#7C3AED") else Color.parseColor("#252A3A")
                )
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    editor.selectLayer(info.index)
                    selectTool(EditorTool.MOVE)
                    refreshLayersSheet()
                }
            })
        }
        layerScroll.addView(layerRow)
        layersSheet.addView(layerScroll)

        // Active layer quick controls: Reorder, Rotate, Resize, Edit/Draw, Delete
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun miniBtn(label: String, bgHex: String = "#252A3A", action: () -> Unit): Button =
            Button(this).apply {
                text = label
                textSize = 11f
                isAllCaps = false
                maxLines = 1
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(dp(9), 0, dp(9), 0)
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor(bgHex))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { action() }
            }

        controlsRow.addView(miniBtn("Up ▲") {
            editor.moveLayerUp()
            refreshLayersSheet()
        })
        controlsRow.addView(miniBtn("Down ▼") {
            editor.moveLayerDown()
            refreshLayersSheet()
        })
        controlsRow.addView(miniBtn("Rot -15°") {
            editor.rotateActiveImageBy(-15f)
        })
        controlsRow.addView(miniBtn("Rot +15°") {
            editor.rotateActiveImageBy(15f)
        })
        controlsRow.addView(miniBtn("Delete", "#B91C1C") {
            editor.deleteActiveLayer()
            refreshLayersSheet()
        })

        layersSheet.addView(controlsRow)
    }

    private fun buildImageQuickStrip(): LinearLayout {
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#E6141822"))
                setStroke(dp(1), Color.parseColor("#343C52"))
            }
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        fun chip(label: String, bgHex: String = "#262B3A", onClick: () -> Unit): Button =
            Button(this).apply {
                text = label
                textSize = 11f
                isAllCaps = false
                maxLines = 1
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor(bgHex))
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(dp(9), 0, dp(9), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener { onClick() }
            }

        strip.addView(chip("1:1") { editor.cropSelectedImageAspect(1f) })
        strip.addView(chip("4:3") { editor.cropSelectedImageAspect(4f / 3f) })
        strip.addView(chip("16:9") { editor.cropSelectedImageAspect(16f / 9f) })
        strip.addView(chip("Full") { editor.cropSelectedImageAspect(null) })
        strip.addView(chip("Rot +15°") { editor.rotateActiveImageBy(15f) })
        strip.addView(chip("Front") { editor.bringSelectedImageToFront() })
        strip.addView(chip("Delete", "#B91C1C") { editor.deleteSelectedImage() }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = 0
        })
        return strip
    }

    private fun openCaptionSheet(
        editingIndex: Int?,
        initialText: String,
        initialColor: Int,
        initialScale: Float
    ) {
        var activeColor = initialColor
        var activeScale = initialScale.coerceIn(0.5f, 2.0f)

        captionSheet.removeAllViews()
        captionSheet.visibility = View.VISIBLE

        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        topHeader.addView(TextView(this).apply {
            text = if (editingIndex == null) "New Caption" else "Edit Caption"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        topHeader.addView(Button(this).apply {
            text = "Close"
            textSize = 11f
            isAllCaps = false
            maxLines = 1
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(dp(10), 0, dp(10), 0)
            setTextColor(Color.parseColor("#C5CCE0"))
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#242938"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30))
            setOnClickListener { captionSheet.visibility = View.GONE }
        })
        captionSheet.addView(topHeader)

        val previewBox = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#232734"))
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val previewText = TextView(this).apply {
            gravity = Gravity.CENTER
            text = if (initialText.isBlank()) "PREVIEW TEXT" else initialText.uppercase()
            textSize = 18f * activeScale
            setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD))
            setTextColor(activeColor)
            setShadowLayer(4f, 0f, 3f, Color.BLACK)
        }
        previewBox.addView(previewText, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        captionSheet.addView(previewBox)

        val input = EditText(this).apply {
            hint = "Write your caption..."
            setText(initialText)
            setSelection(text.length)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7D86A1"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#0F1117"))
                setStroke(dp(1), Color.parseColor("#3B445E"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val str = s?.toString()?.trim().orEmpty()
                    previewText.text = if (str.isEmpty()) "PREVIEW TEXT" else str.uppercase()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        captionSheet.addView(input)

        val colorScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val sheetDots = mutableListOf<Pair<Int, View>>()
        fun refreshSheetDots() {
            sheetDots.forEach { (hexColor, dot) ->
                val isSelected = hexColor == activeColor
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(hexColor)
                    setStroke(
                        if (isSelected) dp(3) else dp(1),
                        if (isSelected) Color.WHITE else Color.parseColor("#4D5670")
                    )
                }
                dot.scaleX = if (isSelected) 1.12f else 1.0f
                dot.scaleY = if (isSelected) 1.12f else 1.0f
            }
        }
        palette.forEach { hexColor ->
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    activeColor = hexColor
                    previewText.setTextColor(activeColor)
                    refreshSheetDots()
                }
            }
            sheetDots.add(hexColor to dot)
            colorRow.addView(dot)
        }
        refreshSheetDots()
        colorScroll.addView(colorRow)
        captionSheet.addView(colorScroll)

        val scaleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
        val scaleLabel = TextView(this).apply {
            text = "Scale: ${(activeScale * 100f).toInt()}%"
            textSize = 11f
            setTextColor(Color.parseColor("#C5CCE0"))
        }
        scaleRow.addView(scaleLabel, LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT))

        val initialProgress = ((activeScale * 100f).toInt() - 50).coerceIn(0, 150)
        scaleRow.addView(SeekBar(this).apply {
            max = 150
            progress = initialProgress
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    activeScale = (p + 50) / 100f
                    scaleLabel.text = "Scale: ${(activeScale * 100f).toInt()}%"
                    previewText.textSize = 18f * activeScale
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        captionSheet.addView(scaleRow)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (editingIndex != null) {
            actions.addView(Button(this).apply {
                text = "Delete"
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#B91C1C"))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    editor.removeElementAt(editingIndex)
                    captionSheet.visibility = View.GONE
                    refreshLayersSheet()
                }
            })
        }
        actions.addView(Button(this).apply {
            text = if (editingIndex == null) "Add to Canvas" else "Apply"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#7C3AED"))
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
            setOnClickListener {
                val cleaned = input.text.toString().trim()
                if (cleaned.isNotEmpty()) {
                    if (editingIndex == null) {
                        editor.addCaption(cleaned, activeColor, activeScale)
                    } else {
                        editor.updateCaptionAt(editingIndex, cleaned.uppercase(), activeColor, activeScale)
                    }
                    captionSheet.visibility = View.GONE
                    selectTool(EditorTool.MOVE)
                    refreshLayersSheet()
                } else {
                    Toast.makeText(this@MainActivity, "Type a caption first", Toast.LENGTH_SHORT).show()
                }
            }
        })
        captionSheet.addView(actions)
    }

    private fun applySelectedColor(newColor: Int) {
        selectedColor = newColor
        editor.setColor(newColor)
        refreshSwatchSelection()
    }

    private fun selectTool(tool: EditorTool) {
        selectedTool = tool
        editor.setTool(tool)
        toolButtons.forEach { (mode, button) ->
            val isActive = mode == tool
            button.backgroundTintList = ColorStateList.valueOf(
                if (isActive) Color.parseColor("#7C3AED") else Color.parseColor("#262B3A")
            )
            button.setTextColor(if (isActive) Color.WHITE else Color.parseColor("#D8DDF0"))
        }
    }

    private fun refreshSwatchSelection() {
        swatchViews.forEach { (hexColor, view) ->
            val isSelected = hexColor == selectedColor
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(hexColor)
                setStroke(
                    if (isSelected) dp(3) else dp(1),
                    if (isSelected) Color.WHITE else Color.parseColor("#464D63")
                )
            }
            view.scaleX = if (isSelected) 1.12f else 1.0f
            view.scaleY = if (isSelected) 1.12f else 1.0f
        }
    }

    private fun pillButton(label: String, bgColor: Int, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            maxLines = 1
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(bgColor)
            setPadding(dp(12), 0, dp(12), 0)
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setOnClickListener { action() }
        }

    private fun toolActionButton(
        label: String,
        iconResId: Int? = null,
        action: () -> Unit
    ): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            maxLines = 1
            setTextColor(Color.parseColor("#D8DDF0"))
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#262B3A"))
            setPadding(dp(12), 0, dp(12), 0)
            compoundDrawablePadding = dp(6)
            if (iconResId != null) {
                setCompoundDrawablesWithIntrinsicBounds(iconResId, 0, 0, 0)
            }
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply {
                marginEnd = dp(8)
            }
            setOnClickListener { action() }
        }

    private fun exportImage() {
        val bitmap = editor.exportBitmap(includeSelectionGuides = false)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "MemeLab-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MemeLab")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            Toast.makeText(this, "Export failed", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            Toast.makeText(this, "Saved to Pictures/MemeLab", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Couldn't save image", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

enum class EditorTool { MOVE, BRUSH, ERASER, EYEDROPPER }

data class LayerSummary(val index: Int, val label: String)

private sealed interface CanvasElement {
    fun cloneItem(): CanvasElement
}

private data class ImageLayer(
    val title: String,
    var bitmap: Bitmap,
    val originalBitmap: Bitmap,
    var xRatio: Float,
    var yRatio: Float,
    var userScale: Float = 1.0f,
    var rotationDeg: Float = 0f
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy(
        bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true),
        originalBitmap = originalBitmap.copy(Bitmap.Config.ARGB_8888, true)
    )
}

private data class StrokeElement(
    val path: Path,
    val color: Int,
    val width: Float,
    val mode: EditorTool
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy(path = Path(path))
}

private data class CaptionItem(
    var text: String,
    var color: Int,
    var xRatio: Float,
    var yRatio: Float,
    var scale: Float = 1.0f
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy()
}

class MemeCanvasView(context: android.content.Context) : View(context) {
    var onCaptionTap: ((Int, String, Int, Float) -> Unit)? = null
    var onActiveImageChanged: ((Boolean) -> Unit)? = null
    var onElementsMutated: (() -> Unit)? = null
    var onColorSampled: ((Int, Boolean) -> Unit)? = null

    private val elements = mutableListOf<CanvasElement>()
    private val undoStack = mutableListOf<List<CanvasElement>>()
    private val redoStack = mutableListOf<List<CanvasElement>>()

    private var tool = EditorTool.MOVE
    private var color = Color.RED
    private var brushSize = 18f
    private var activeStroke: StrokeElement? = null
    private var activeLayerIndex: Int? = null
    private var selectedImageIndex: Int? = null
    private var draggedCaptionIndex: Int? = null
    private var draggedImageIndex: Int? = null

    private var drawingImageIndex: Int? = null
    private var lastImgBmpX = 0f
    private var lastImgBmpY = 0f

    private var pinchInitialDist = 0f
    private var pinchInitialScale = 1.0f
    private var pinchInitialAngle = 0f
    private var pinchInitialRotation = 0f
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f

    private var downX = 0f
    private var downY = 0f
    private var movedBeyondTap = false

    private var isSamplingColor = false
    private var loupeX = 0f
    private var loupeY = 0f
    private var sampledColor = Color.RED

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isFilterBitmap = true
    }

    init {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    fun getActiveLayerIndex(): Int? = activeLayerIndex

    fun getLayerSummaries(): List<LayerSummary> {
        var photoCounter = 0
        return elements.mapIndexed { idx, item ->
            val label = when (item) {
                is ImageLayer -> {
                    photoCounter++
                    "Photo $photoCounter"
                }
                is CaptionItem -> "Text: ${item.text.take(10)}"
                is StrokeElement -> "Draw"
            }
            LayerSummary(idx, label)
        }
    }

    fun selectLayer(index: Int) {
        if (index !in elements.indices) return
        activeLayerIndex = index
        selectedImageIndex = if (elements[index] is ImageLayer) index else null
        notifySelectedImageState()
        invalidate()
    }

    fun moveLayerUp() {
        val idx = activeLayerIndex ?: return
        if (idx !in elements.indices || idx >= elements.lastIndex) return
        saveState()
        val item = elements.removeAt(idx)
        val nextIdx = idx + 1
        elements.add(nextIdx, item)
        activeLayerIndex = nextIdx
        if (item is ImageLayer) selectedImageIndex = nextIdx
        notifySelectedImageState()
        invalidate()
    }

    fun moveLayerDown() {
        val idx = activeLayerIndex ?: return
        if (idx !in elements.indices || idx <= 0) return
        saveState()
        val item = elements.removeAt(idx)
        val prevIdx = idx - 1
        elements.add(prevIdx, item)
        activeLayerIndex = prevIdx
        if (item is ImageLayer) selectedImageIndex = prevIdx
        notifySelectedImageState()
        invalidate()
    }

    fun rotateActiveImageBy(deltaDeg: Float) {
        val idx = selectedImageIndex ?: activeLayerIndex ?: return
        val layer = elements.getOrNull(idx) as? ImageLayer ?: return
        saveState()
        layer.rotationDeg = (layer.rotationDeg + deltaDeg) % 360f
        invalidate()
    }

    fun deleteActiveLayer() {
        val idx = activeLayerIndex ?: selectedImageIndex ?: return
        removeElementAt(idx)
    }

    private fun notifySelectedImageState() {
        val valid = selectedImageIndex?.let { elements.getOrNull(it) is ImageLayer } == true
        if (!valid) selectedImageIndex = null
        onActiveImageChanged?.invoke(valid)
    }

    fun setTool(value: EditorTool) {
        tool = value
        if (value != EditorTool.EYEDROPPER) {
            isSamplingColor = false
        }
        invalidate()
    }

    fun setColor(value: Int) {
        color = value
    }

    fun setBrushSize(value: Float) {
        brushSize = value.coerceIn(2f, 110f)
    }

    fun cropSelectedImageAspect(aspectRatio: Float?) {
        val index = selectedImageIndex ?: return
        val layer = elements.getOrNull(index) as? ImageLayer ?: return
        saveState()
        val source = layer.originalBitmap
        if (aspectRatio == null) {
            layer.bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
            invalidate()
            return
        }

        val srcW = source.width
        val srcH = source.height
        val srcRatio = srcW.toFloat() / srcH.toFloat()

        val cropRect = if (srcRatio > aspectRatio) {
            val targetW = (srcH * aspectRatio).toInt().coerceAtLeast(1)
            val left = ((srcW - targetW) / 2).coerceAtLeast(0)
            Rect(left, 0, (left + targetW).coerceAtMost(srcW), srcH)
        } else {
            val targetH = (srcW / aspectRatio).toInt().coerceAtLeast(1)
            val top = ((srcH - targetH) / 2).coerceAtLeast(0)
            Rect(0, top, srcW, (top + targetH).coerceAtMost(srcH))
        }

        layer.bitmap = Bitmap.createBitmap(
            source,
            cropRect.left,
            cropRect.top,
            cropRect.width().coerceAtLeast(1),
            cropRect.height().coerceAtLeast(1)
        ).copy(Bitmap.Config.ARGB_8888, true)
        invalidate()
    }

    fun bringSelectedImageToFront() {
        val index = selectedImageIndex ?: return
        if (index !in elements.indices) return
        val item = elements[index]
        if (item !is ImageLayer) return
        saveState()
        elements.removeAt(index)
        elements.add(item)
        selectedImageIndex = elements.lastIndex
        activeLayerIndex = elements.lastIndex
        notifySelectedImageState()
        onElementsMutated?.invoke()
        invalidate()
    }

    fun deleteSelectedImage() {
        val index = selectedImageIndex ?: return
        removeElementAt(index)
    }

    private fun snapshot(): List<CanvasElement> = elements.map { it.cloneItem() }

    private fun saveState() {
        undoStack.add(snapshot())
        if (undoStack.size > 25) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(snapshot())
            elements.clear()
            elements.addAll(undoStack.removeAt(undoStack.lastIndex))
            activeLayerIndex = elements.indices.lastOrNull()
            selectedImageIndex = activeLayerIndex?.takeIf { elements[it] is ImageLayer }
            notifySelectedImageState()
            invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(snapshot())
            elements.clear()
            elements.addAll(redoStack.removeAt(redoStack.lastIndex))
            activeLayerIndex = elements.indices.lastOrNull()
            selectedImageIndex = activeLayerIndex?.takeIf { elements[it] is ImageLayer }
            notifySelectedImageState()
            invalidate()
        }
    }

    fun addImage(bitmap: Bitmap) {
        saveState()
        val maxSide = 1280
        val scale = min(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val mutableMain = scaled.copy(Bitmap.Config.ARGB_8888, true)
        val mutableBackup = scaled.copy(Bitmap.Config.ARGB_8888, true)

        val existingImages = elements.count { it is ImageLayer }
        val shift = ((existingImages % 4) - 1.5f) * 0.05f
        elements.add(
            ImageLayer(
                title = "Photo ${existingImages + 1}",
                bitmap = mutableMain,
                originalBitmap = mutableBackup,
                xRatio = (0.5f + shift).coerceIn(0.2f, 0.8f),
                yRatio = (0.5f + shift).coerceIn(0.2f, 0.8f),
                userScale = 0.85f,
                rotationDeg = 0f
            )
        )
        selectedImageIndex = elements.lastIndex
        activeLayerIndex = elements.lastIndex
        notifySelectedImageState()
        invalidate()
    }

    fun addCaption(text: String, captionColor: Int = color, scale: Float = 1.0f) {
        saveState()
        val existingCount = elements.count { it is CaptionItem }
        val yRatio = when (existingCount) {
            0 -> 0.14f
            1 -> 0.86f
            else -> (0.28f + (existingCount % 4) * 0.14f)
        }
        elements.add(CaptionItem(text.uppercase(), captionColor, 0.5f, yRatio, scale.coerceIn(0.5f, 2.0f)))
        activeLayerIndex = elements.lastIndex
        selectedImageIndex = null
        notifySelectedImageState()
        invalidate()
    }

    fun updateCaptionAt(index: Int, newText: String, newColor: Int, newScale: Float) {
        val item = elements.getOrNull(index) as? CaptionItem ?: return
        saveState()
        item.text = newText
        item.color = newColor
        item.scale = newScale.coerceIn(0.5f, 2.0f)
        invalidate()
    }

    fun removeElementAt(index: Int) {
        if (index in elements.indices) {
            saveState()
            elements.removeAt(index)
            if (selectedImageIndex == index) {
                selectedImageIndex = elements.indexOfLast { it is ImageLayer }.takeIf { it >= 0 }
            }
            activeLayerIndex = elements.indices.lastOrNull()
            notifySelectedImageState()
            invalidate()
        }
    }

    fun clearArtwork() {
        saveState()
        elements.clear()
        selectedImageIndex = null
        activeLayerIndex = null
        notifySelectedImageState()
        invalidate()
    }

    private fun imageMetrics(layer: ImageLayer): ImageMetrics {
        val img = layer.bitmap
        val baseScale = min(width.toFloat() / img.width, height.toFloat() / img.height)
        val totalScale = baseScale * layer.userScale
        val cx = width * layer.xRatio
        val cy = height * layer.yRatio
        return ImageMetrics(cx, cy, totalScale, img.width * totalScale, img.height * totalScale)
    }

    private data class ImageMetrics(
        val cx: Float,
        val cy: Float,
        val totalScale: Float,
        val drawnW: Float,
        val drawnH: Float
    )

    private fun viewToBitmapPoint(layer: ImageLayer, vx: Float, vy: Float): FloatArray? {
        if (width <= 0 || height <= 0) return null
        val m = imageMetrics(layer)
        val dx = vx - m.cx
        val dy = vy - m.cy
        val rad = Math.toRadians((-layer.rotationDeg).toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val unrotX = dx * cosA - dy * sinA
        val unrotY = dx * sinA + dy * cosA
        val bx = (unrotX / m.totalScale) + (layer.bitmap.width * 0.5f)
        val by = (unrotY / m.totalScale) + (layer.bitmap.height * 0.5f)
        return floatArrayOf(bx, by)
    }

    private fun isPointInsideImage(layer: ImageLayer, vx: Float, vy: Float): Boolean {
        val pt = viewToBitmapPoint(layer, vx, vy) ?: return false
        return pt[0] in 0f..layer.bitmap.width.toFloat() && pt[1] in 0f..layer.bitmap.height.toFloat()
    }

    private fun drawStrokeOnImageBitmap(
        layer: ImageLayer,
        fromBx: Float,
        fromBy: Float,
        toBx: Float,
        toBy: Float
    ) {
        val m = imageMetrics(layer)
        val bmpBrushWidth = (brushSize / m.totalScale).coerceAtLeast(2f)
        val bmpCanvas = Canvas(layer.bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = bmpBrushWidth
            if (tool == EditorTool.ERASER) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                color = Color.TRANSPARENT
            } else {
                color = this@MemeCanvasView.color
            }
        }
        bmpCanvas.drawLine(fromBx, fromBy, toBx, toBy, p)
    }

    private fun renderArtwork(canvas: Canvas, includeSelectionGuides: Boolean) {
        canvas.drawColor(Color.WHITE)
        elements.forEachIndexed { idx, item ->
            when (item) {
                is ImageLayer -> {
                    drawImageLayer(canvas, item)
                    if (includeSelectionGuides && tool == EditorTool.MOVE && idx == selectedImageIndex) {
                        drawImageSelectionOutline(canvas, item)
                    }
                }
                is StrokeElement -> drawStroke(canvas, item)
                is CaptionItem -> drawCaption(canvas, item)
            }
        }
        activeStroke?.let { drawStroke(canvas, it) }
    }

    private fun drawImageLayer(canvas: Canvas, layer: ImageLayer) {
        if (width <= 0 || height <= 0) return
        val m = imageMetrics(layer)
        val matrix = Matrix().apply {
            postTranslate(-layer.bitmap.width * 0.5f, -layer.bitmap.height * 0.5f)
            postScale(m.totalScale, m.totalScale)
            postRotate(layer.rotationDeg)
            postTranslate(m.cx, m.cy)
        }
        canvas.drawBitmap(layer.bitmap, matrix, paint)
    }

    private fun drawImageSelectionOutline(canvas: Canvas, layer: ImageLayer) {
        val m = imageMetrics(layer)
        canvas.save()
        canvas.translate(m.cx, m.cy)
        canvas.rotate(layer.rotationDeg)
        val halfW = m.drawnW * 0.5f
        val halfH = m.drawnH * 0.5f

        paint.xfermode = null
        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.parseColor("#7C3AED")
        canvas.drawRect(-halfW, -halfH, halfW, halfH, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        val r = 10f
        canvas.drawCircle(-halfW, -halfH, r, paint)
        canvas.drawCircle(halfW, -halfH, r, paint)
        canvas.drawCircle(-halfW, halfH, r, paint)
        canvas.drawCircle(halfW, halfH, r, paint)
        canvas.restore()
    }

    private fun drawStroke(canvas: Canvas, stroke: StrokeElement) {
        paint.color = if (stroke.mode == EditorTool.ERASER) Color.WHITE else stroke.color
        paint.strokeWidth = stroke.width
        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.xfermode = null
        canvas.drawPath(stroke.path, paint)
    }

    private fun captionTextSizePx(caption: CaptionItem): Float =
        ((min(width, height) * 0.068f).coerceIn(34f, 84f)) * caption.scale

    private fun captionBounds(caption: CaptionItem): RectF {
        val textSizePx = captionTextSizePx(caption)
        paint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        paint.textSize = textSizePx
        val measuredWidth = paint.measureText(caption.text).coerceAtLeast(textSizePx)
        val cx = width * caption.xRatio
        val cy = height * caption.yRatio
        val padX = textSizePx * 0.65f
        val padY = textSizePx * 0.85f
        return RectF(
            cx - measuredWidth / 2f - padX,
            cy - textSizePx - padY,
            cx + measuredWidth / 2f + padX,
            cy + padY
        )
    }

    private fun drawCaption(canvas: Canvas, caption: CaptionItem) {
        val cx = width * caption.xRatio
        val cy = height * caption.yRatio
        val textSizePx = captionTextSizePx(caption)

        paint.xfermode = null
        paint.alpha = 255
        paint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = textSizePx

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = (textSizePx * 0.14f).coerceAtLeast(5f)
        paint.color = Color.BLACK
        canvas.drawText(caption.text, cx, cy, paint)

        paint.style = Paint.Style.FILL
        paint.color = caption.color
        canvas.drawText(caption.text, cx, cy, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    private fun sampleColorAt(x: Float, y: Float): Int {
        if (width <= 0 || height <= 0) return color
        val clampedX = x.toInt().coerceIn(0, width - 1)
        val clampedY = y.toInt().coerceIn(0, height - 1)
        val temp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val tempCanvas = Canvas(temp)
        renderArtwork(tempCanvas, includeSelectionGuides = false)
        val pixel = temp.getPixel(clampedX, clampedY)
        temp.recycle()
        return Color.rgb(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderArtwork(canvas, includeSelectionGuides = true)

        if (isSamplingColor && width > 0 && height > 0) {
            val radius = (min(width, height) * 0.11f).coerceIn(48f, 96f)
            val lensCenterX = loupeX.coerceIn(radius + 12f, width - radius - 12f)
            val lensCenterY = (loupeY - radius * 1.65f).coerceIn(radius + 12f, height - radius - 12f)

            paint.xfermode = null
            paint.alpha = 255
            paint.style = Paint.Style.FILL
            paint.color = sampledColor
            canvas.drawCircle(lensCenterX, lensCenterY, radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            paint.color = Color.WHITE
            canvas.drawCircle(lensCenterX, lensCenterY, radius, paint)

            paint.strokeWidth = 3f
            paint.color = Color.BLACK
            canvas.drawCircle(lensCenterX, lensCenterY, radius + 3.5f, paint)

            paint.strokeWidth = 2.5f
            paint.color = if (Color.luminance(sampledColor) > 0.5) Color.BLACK else Color.WHITE
            canvas.drawLine(lensCenterX - 12f, lensCenterY, lensCenterX + 12f, lensCenterY, paint)
            canvas.drawLine(lensCenterX, lensCenterY - 12f, lensCenterX, lensCenterY + 12f, paint)
        }
    }

    private fun hitTestCaptionIndex(x: Float, y: Float): Int? {
        for (i in elements.indices.reversed()) {
            val item = elements[i]
            if (item is CaptionItem && captionBounds(item).contains(x, y)) {
                return i
            }
        }
        return null
    }

    private fun hitTestImageIndex(x: Float, y: Float): Int? {
        if (width <= 0 || height <= 0) return null
        for (i in elements.indices.reversed()) {
            val item = elements[i]
            if (item is ImageLayer && isPointInsideImage(item, x, y)) {
                return i
            }
        }
        return null
    }

    private fun pointerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0))
    }

    private fun pointerAngleDeg(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return Math.toDegrees(
            atan2((event.getY(1) - event.getY(0)).toDouble(), (event.getX(1) - event.getX(0)).toDouble())
        ).toFloat()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        if (tool == EditorTool.EYEDROPPER) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    isSamplingColor = true
                    loupeX = x
                    loupeY = y
                    sampledColor = sampleColorAt(x, y)
                    onColorSampled?.invoke(sampledColor, false)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    sampledColor = sampleColorAt(x, y)
                    isSamplingColor = false
                    onColorSampled?.invoke(sampledColor, true)
                    invalidate()
                    return true
                }
            }
            return true
        }

        if (tool == EditorTool.BRUSH || tool == EditorTool.ERASER) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    drawingImageIndex = null
                    activeStroke = null

                    val targetIdx = hitTestImageIndex(x, y)
                        ?: selectedImageIndex?.takeIf { elements.getOrNull(it) is ImageLayer }

                    val targetLayer = targetIdx?.let { elements.getOrNull(it) as? ImageLayer }
                    if (targetLayer != null && isPointInsideImage(targetLayer, x, y)) {
                        saveState()
                        selectedImageIndex = targetIdx
                        activeLayerIndex = targetIdx
                        notifySelectedImageState()
                        drawingImageIndex = targetIdx
                        val pt = viewToBitmapPoint(targetLayer, x, y)
                        if (pt != null) {
                            lastImgBmpX = pt[0]
                            lastImgBmpY = pt[1]
                            drawStrokeOnImageBitmap(targetLayer, lastImgBmpX, lastImgBmpY, lastImgBmpX, lastImgBmpY)
                        }
                        invalidate()
                        return true
                    }

                    saveState()
                    val p = Path().apply { moveTo(x, y) }
                    activeStroke = StrokeElement(p, color, brushSize, tool)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val imgIdx = drawingImageIndex
                    val targetLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                    if (targetLayer != null) {
                        val pt = viewToBitmapPoint(targetLayer, x, y)
                        if (pt != null) {
                            drawStrokeOnImageBitmap(targetLayer, lastImgBmpX, lastImgBmpY, pt[0], pt[1])
                            lastImgBmpX = pt[0]
                            lastImgBmpY = pt[1]
                        }
                        invalidate()
                        return true
                    }

                    activeStroke?.path?.lineTo(x, y)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (drawingImageIndex != null) {
                        drawingImageIndex = null
                        invalidate()
                        return true
                    }
                    activeStroke?.let {
                        elements.add(it)
                        activeLayerIndex = elements.lastIndex
                    }
                    activeStroke = null
                    invalidate()
                    return true
                }
            }
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                movedBeyondTap = false
                draggedCaptionIndex = null
                draggedImageIndex = null
                pinchInitialDist = 0f

                val touchedCaption = hitTestCaptionIndex(x, y)
                if (touchedCaption != null) {
                    saveState()
                    draggedCaptionIndex = touchedCaption
                    activeLayerIndex = touchedCaption
                    return true
                }

                val touchedImage = hitTestImageIndex(x, y)
                if (touchedImage != null) {
                    saveState()
                    selectedImageIndex = touchedImage
                    activeLayerIndex = touchedImage
                    notifySelectedImageState()
                    draggedImageIndex = touchedImage
                    val layer = elements[touchedImage] as ImageLayer
                    dragOffsetX = x - (width * layer.xRatio)
                    dragOffsetY = y - (height * layer.yRatio)
                    invalidate()
                    return true
                }

                selectedImageIndex = null
                notifySelectedImageState()
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val imgIdx = draggedImageIndex ?: selectedImageIndex
                val imgLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && event.pointerCount >= 2) {
                    if (draggedImageIndex == null) {
                        saveState()
                        draggedImageIndex = imgIdx
                    }
                    pinchInitialDist = pointerDistance(event).coerceAtLeast(1f)
                    pinchInitialScale = imgLayer.userScale
                    pinchInitialAngle = pointerAngleDeg(event)
                    pinchInitialRotation = imgLayer.rotationDeg
                    return true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (hypot(x - downX, y - downY) > 14f) {
                    movedBeyondTap = true
                }

                val capIdx = draggedCaptionIndex
                val caption = capIdx?.let { elements.getOrNull(it) as? CaptionItem }
                if (caption != null && width > 0 && height > 0) {
                    caption.xRatio = (x / width).coerceIn(0.08f, 0.92f)
                    caption.yRatio = (y / height).coerceIn(0.08f, 0.92f)
                    invalidate()
                    return true
                }

                val imgIdx = draggedImageIndex
                val imgLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && width > 0 && height > 0) {
                    if (event.pointerCount >= 2) {
                        val dist = pointerDistance(event)
                        val angle = pointerAngleDeg(event)
                        if (pinchInitialDist <= 0f) {
                            pinchInitialDist = dist.coerceAtLeast(1f)
                            pinchInitialScale = imgLayer.userScale
                            pinchInitialAngle = angle
                            pinchInitialRotation = imgLayer.rotationDeg
                        } else if (dist > 1f) {
                            imgLayer.userScale = (pinchInitialScale * (dist / pinchInitialDist)).coerceIn(0.15f, 4.0f)
                            imgLayer.rotationDeg = (pinchInitialRotation + (angle - pinchInitialAngle)) % 360f
                        }
                        val midX = (event.getX(0) + event.getX(1)) * 0.5f
                        val midY = (event.getY(0) + event.getY(1)) * 0.5f
                        imgLayer.xRatio = (midX / width).coerceIn(0.02f, 0.98f)
                        imgLayer.yRatio = (midY / height).coerceIn(0.02f, 0.98f)
                    } else {
                        imgLayer.xRatio = ((x - dragOffsetX) / width).coerceIn(0.02f, 0.98f)
                        imgLayer.yRatio = ((y - dragOffsetY) / height).coerceIn(0.02f, 0.98f)
                    }
                    invalidate()
                    return true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                pinchInitialDist = 0f
                val imgLayer = draggedImageIndex?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && event.pointerCount >= 2) {
                    val remainingIdx = if (event.actionIndex == 0) 1 else 0
                    dragOffsetX = event.getX(remainingIdx) - (width * imgLayer.xRatio)
                    dragOffsetY = event.getY(remainingIdx) - (height * imgLayer.yRatio)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val capIdx = draggedCaptionIndex
                if (capIdx != null) {
                    draggedCaptionIndex = null
                    val caption = elements.getOrNull(capIdx) as? CaptionItem
                    if (!movedBeyondTap && event.actionMasked == MotionEvent.ACTION_UP && caption != null) {
                        if (undoStack.isNotEmpty()) undoStack.removeAt(undoStack.lastIndex)
                        onCaptionTap?.invoke(capIdx, caption.text, caption.color, caption.scale)
                    }
                    invalidate()
                    return true
                }

                if (draggedImageIndex != null) {
                    if (!movedBeyondTap && undoStack.isNotEmpty()) {
                        undoStack.removeAt(undoStack.lastIndex)
                    }
                    draggedImageIndex = null
                    pinchInitialDist = 0f
                    invalidate()
                    return true
                }
            }
        }
        return true
    }

    fun exportBitmap(includeSelectionGuides: Boolean = false): Bitmap {
        val out = Bitmap.createBitmap(maxOf(width, 1), maxOf(height, 1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        renderArtwork(canvas, includeSelectionGuides = includeSelectionGuides)
        return out
    }
}
