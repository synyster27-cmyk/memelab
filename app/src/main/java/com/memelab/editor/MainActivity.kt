package com.memelab.editor

import android.content.ContentValues
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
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
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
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
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private lateinit var editor: MemeCanvasView
    private lateinit var brushSizeLabel: TextView
    private lateinit var captionSheet: LinearLayout
    private lateinit var colorSheet: LinearLayout
    private lateinit var layersPanel: LinearLayout
    private lateinit var layersListContainer: LinearLayout
    private lateinit var layersToggleButton: ImageButton
    private lateinit var activeColorButton: ImageButton
    private lateinit var opacityLabel: TextView
    private lateinit var opacitySeekBar: SeekBar
    private lateinit var brushSubBar: LinearLayout
    private lateinit var smoothLabel: TextView
    private var isUpdatingOpacityUi = false

    private val toolButtons = mutableMapOf<EditorTool, ImageButton>()
    private val brushStyleButtons = mutableMapOf<BrushStyle, Button>()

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
    private var selectedBrushStyle = BrushStyle.PEN
    private var returnToColorPickerAfterSample = false

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try {
                contentResolver.openInputStream(it)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap != null) {
                        editor.addImage(bitmap)
                        selectTool(EditorTool.MOVE)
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
        header.addView(headerIconButton(R.drawable.ic_undo, "Undo", Color.parseColor("#262B3A")) {
            editor.undo()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(36)).apply {
                marginEnd = dp(6)
            }
        })
        header.addView(headerIconButton(R.drawable.ic_redo, "Redo", Color.parseColor("#262B3A")) {
            editor.redo()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(36)).apply {
                marginEnd = dp(8)
            }
        })
        header.addView(headerSaveButton(accentPurple) {
            exportImage()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(36))
        })
        root.addView(header)

        editor = MemeCanvasView(this).apply {
            setColor(selectedColor)
            setTool(selectedTool)
            setBrushStyle(selectedBrushStyle)
            onLayersChanged = { refreshLayersPanel() }
            onCaptionTap = { index, currentText, currentColor, currentScale ->
                openCaptionSheet(
                    editingIndex = index,
                    initialText = currentText,
                    initialColor = currentColor,
                    initialScale = currentScale
                )
            }
            onColorSampled = { sampledColor, finishedPicking ->
                applySelectedColor(sampledColor)
                if (finishedPicking) {
                    if (returnToColorPickerAfterSample) {
                        returnToColorPickerAfterSample = false
                        selectTool(EditorTool.BRUSH)
                        openColorSheet(sampledColor)
                    } else {
                        selectTool(EditorTool.BRUSH)
                    }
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

        captionSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(16).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#141822"))
                setStroke(dp(1), Color.parseColor("#2E3548"))
            }
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        colorSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(18).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#171A22"))
                setStroke(dp(1), Color.parseColor("#32394D"))
            }
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        layersPanel = buildLayersPanel()

        val stage = FrameLayout(this).apply {
            setBackgroundColor(stageDark)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(canvasCard, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(layersPanel, FrameLayout.LayoutParams(
                dp(196),
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END
            ))
            addView(colorSheet, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                setMargins(dp(10), dp(10), dp(10), dp(10))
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

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surfaceDark)
            setPadding(0, dp(8), 0, dp(12))
        }

        brushSubBar = buildBrushSubBar()
        bottomPanel.addView(brushSubBar)

        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(2), dp(16), dp(8))
        }

        brushSizeLabel = TextView(this).apply {
            text = "Size: 18px"
            textSize = 12f
            setTextColor(Color.parseColor("#C5CCE0"))
        }
        sizeRow.addView(brushSizeLabel, LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT))

        val seekBar = SeekBar(this).apply {
            max = 118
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

        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(12), dp(2), dp(12), dp(4))
            clipToPadding = false
        }
        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        activeColorButton = ImageButton(this).apply {
            contentDescription = "Color Picker"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(42)).apply {
                marginEnd = dp(8)
            }
            setOnClickListener {
                toggleColorSheet()
            }
        }
        toolRow.addView(activeColorButton)

        toolRow.addView(iconOnlyButton(R.drawable.ic_add_photo_plus, "Image") {
            imagePicker.launch("image/*")
        })
        toolRow.addView(iconOnlyButton(R.drawable.ic_text, "Text") {
            openCaptionSheet(
                editingIndex = null,
                initialText = "",
                initialColor = selectedColor,
                initialScale = 1.0f
            )
        })

        val modeButtons = listOf(
            Pair(EditorTool.MOVE, R.drawable.ic_move),
            Pair(EditorTool.BRUSH, R.drawable.ic_brush),
            Pair(EditorTool.ERASER, R.drawable.ic_eraser),
            Pair(EditorTool.EYEDROPPER, R.drawable.ic_eyedropper)
        )
        modeButtons.forEach { (mode, iconRes) ->
            val btn = iconOnlyButton(iconRes, mode.name) {
                returnToColorPickerAfterSample = false
                selectTool(mode)
            }
            toolButtons[mode] = btn
            toolRow.addView(btn)
        }

        layersToggleButton = iconOnlyButton(R.drawable.ic_layers, "Layers") {
            toggleLayersPanel()
        }
        toolRow.addView(layersToggleButton)

        toolRow.addView(iconOnlyButton(R.drawable.ic_clear, "Clear") {
            editor.clearArtwork()
        })

        toolScroll.addView(toolRow)
        bottomPanel.addView(toolScroll)

        root.addView(bottomPanel)
        setContentView(root)

        applySelectedColor(selectedColor)
        selectBrushStyle(selectedBrushStyle)
        selectTool(EditorTool.MOVE)
        refreshLayersPanel()
        refreshLayersToggleState()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val sysBars = insets.getInsets(WindowInsets.Type.systemBars())
                header.setPadding(dp(16), dp(10) + sysBars.top, dp(16), dp(10))
                bottomPanel.setPadding(0, dp(8), 0, dp(12) + sysBars.bottom)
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
                bottomPanel.setPadding(0, dp(8), 0, dp(12) + bottomInset)
                insets
            }
        }
    }

    private fun headerIconButton(
        iconResId: Int,
        contentDesc: String,
        bgColor: Int,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            contentDescription = contentDesc
            setImageResource(iconResId)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.WHITE)
            }
            backgroundTintList = ColorStateList.valueOf(bgColor)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { action() }
        }

    private fun headerSaveButton(
        bgColor: Int,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            contentDescription = "Save"
            setImageDrawable(SaveIconDrawable(Color.WHITE, dp(18).toFloat()))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(bgColor)
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { action() }
        }

    private class SaveIconDrawable(
        iconColor: Int,
        private val strokePx: Float
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = iconColor
            style = Paint.Style.STROKE
            strokeWidth = (strokePx * 0.11f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val pad = min(w, h) * 0.16f
            val left = b.left + pad
            val top = b.top + pad
            val right = b.right - pad
            val bottom = b.bottom - pad
            val fold = min(right - left, bottom - top) * 0.24f

            val body = Path().apply {
                moveTo(left, top)
                lineTo(right - fold, top)
                lineTo(right, top + fold)
                lineTo(right, bottom)
                lineTo(left, bottom)
                close()
            }
            canvas.drawPath(body, paint)

            val midX = (left + right) * 0.5f
            val slotW = (right - left) * 0.44f
            canvas.drawRect(midX - slotW * 0.5f, top + 1f, midX + slotW * 0.5f, top + (bottom - top) * 0.34f, paint)
            canvas.drawRect(left + (right - left) * 0.22f, top + (bottom - top) * 0.54f, right - (right - left) * 0.22f, bottom - 1f, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun toggleColorSheet() {
        if (colorSheet.visibility == View.VISIBLE) {
            colorSheet.visibility = View.GONE
        } else {
            openColorSheet(selectedColor)
        }
    }

    private fun openColorSheet(initialColor: Int) {
        layersPanel.visibility = View.GONE
        refreshLayersToggleState()
        captionSheet.visibility = View.GONE

        var currentColor = Color.rgb(
            Color.red(initialColor),
            Color.green(initialColor),
            Color.blue(initialColor)
        )
        var modeHsb = true

        colorSheet.removeAllViews()
        colorSheet.visibility = View.VISIBLE

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val closeBtn = Button(this).apply {
            text = "×"
            textSize = 16f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#262B3A"))
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setOnClickListener {
                colorSheet.visibility = View.GONE
            }
        }
        topBar.addView(closeBtn)

        topBar.addView(TextView(this).apply {
            text = "Color"
            textSize = 16f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val confirmBtn = Button(this).apply {
            text = "✓"
            textSize = 16f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#7C3AED"))
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setOnClickListener {
                applySelectedColor(currentColor)
                colorSheet.visibility = View.GONE
            }
        }
        topBar.addView(confirmBtn)
        colorSheet.addView(topBar)

        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val swatchStripButton = Button(this).apply {
            text = "•••"
            textSize = 12f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#262B3A"))
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(36)).apply {
                marginEnd = dp(10)
            }
        }
        previewRow.addView(swatchStripButton)

        val previewBox = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginEnd = dp(10)
            }
        }
        previewRow.addView(previewBox)

        val eyedropperPickBtn = ImageButton(this).apply {
            contentDescription = "Sample from canvas"
            setImageResource(R.drawable.ic_eyedropper)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#262B3A"))
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(36))
            setOnClickListener {
                colorSheet.visibility = View.GONE
                returnToColorPickerAfterSample = true
                selectTool(EditorTool.EYEDROPPER)
            }
        }
        previewRow.addView(eyedropperPickBtn)
        colorSheet.addView(previewRow)

        val quickSwatchesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
        colorSheet.addView(quickSwatchesRow)

        // FIXED: Gravity is assigned separately, not passed as the Float weight.
        val wheelView = ColorWheelDiamondView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(196),
                dp(196)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        colorSheet.addView(wheelView)

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val hsbTab = TextView(this).apply {
            text = "HSB"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }
        val rgbTab = TextView(this).apply {
            text = "RGB"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }
        tabRow.addView(hsbTab)
        tabRow.addView(rgbTab)
        colorSheet.addView(tabRow)

        data class ChannelControl(
            val row: LinearLayout,
            val label: TextView,
            val minusBtn: Button,
            val seekBar: SeekBar,
            val valueText: TextView,
            val plusBtn: Button
        )

        fun makeChannelRow(initialTitle: String, maxVal: Int): ChannelControl {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(4)
                }
            }
            val label = TextView(this).apply {
                text = initialTitle
                textSize = 12f
                setTextColor(Color.WHITE)
            }
            val minusBtn = Button(this).apply {
                text = "−"
                textSize = 14f
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
            val seekBar = SeekBar(this).apply {
                max = maxVal
            }
            val valueText = TextView(this).apply {
                text = "0"
                textSize = 12f
                gravity = Gravity.END
                setTextColor(Color.WHITE)
            }
            val plusBtn = Button(this).apply {
                text = "+"
                textSize = 14f
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
            row.addView(label, LinearLayout.LayoutParams(dp(26), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(minusBtn)
            row.addView(seekBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(valueText, LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(plusBtn)
            return ChannelControl(row, label, minusBtn, seekBar, valueText, plusBtn)
        }

        val ch1 = makeChannelRow("H", 360)
        val ch2 = makeChannelRow("S", 100)
        val ch3 = makeChannelRow("B", 100)
        colorSheet.addView(ch1.row)
        colorSheet.addView(ch2.row)
        colorSheet.addView(ch3.row)

        var syncLock = false

        fun updatePreviewAndTabs() {
            previewBox.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(currentColor)
                setStroke(dp(2), Color.WHITE)
            }
            hsbTab.setTextColor(if (modeHsb) Color.WHITE else Color.parseColor("#7D86A1"))
            rgbTab.setTextColor(if (!modeHsb) Color.WHITE else Color.parseColor("#7D86A1"))
        }

        fun syncControlsFromColor(col: Int) {
            if (syncLock) return
            syncLock = true
            val hsv = FloatArray(3)
            Color.colorToHSV(col, hsv)
            wheelView.setHsv(hsv[0], hsv[1], hsv[2])

            if (modeHsb) {
                ch1.label.text = "H"
                ch2.label.text = "S"
                ch3.label.text = "B"
                ch1.seekBar.max = 360
                ch2.seekBar.max = 100
                ch3.seekBar.max = 100

                val hVal = hsv[0].roundToInt().coerceIn(0, 360)
                val sVal = (hsv[1] * 100f).roundToInt().coerceIn(0, 100)
                val bVal = (hsv[2] * 100f).roundToInt().coerceIn(0, 100)
                ch1.seekBar.progress = hVal
                ch2.seekBar.progress = sVal
                ch3.seekBar.progress = bVal
                ch1.valueText.text = hVal.toString()
                ch2.valueText.text = sVal.toString()
                ch3.valueText.text = bVal.toString()
            } else {
                ch1.label.text = "R"
                ch2.label.text = "G"
                ch3.label.text = "B"
                ch1.seekBar.max = 255
                ch2.seekBar.max = 255
                ch3.seekBar.max = 255

                val rVal = Color.red(col)
                val gVal = Color.green(col)
                val bVal = Color.blue(col)
                ch1.seekBar.progress = rVal
                ch2.seekBar.progress = gVal
                ch3.seekBar.progress = bVal
                ch1.valueText.text = rVal.toString()
                ch2.valueText.text = gVal.toString()
                ch3.valueText.text = bVal.toString()
            }
            updatePreviewAndTabs()
            syncLock = false
        }

        fun applyChannelsToColor() {
            if (syncLock) return
            currentColor = if (modeHsb) {
                Color.HSVToColor(
                    floatArrayOf(
                        ch1.seekBar.progress.toFloat(),
                        ch2.seekBar.progress / 100f,
                        ch3.seekBar.progress / 100f
                    )
                )
            } else {
                Color.rgb(
                    ch1.seekBar.progress,
                    ch2.seekBar.progress,
                    ch3.seekBar.progress
                )
            }
            syncControlsFromColor(currentColor)
        }

        wheelView.onColorChanged = { picked ->
            if (!syncLock) {
                currentColor = picked
                syncControlsFromColor(currentColor)
            }
        }

        fun bindChannelListeners(ctrl: ChannelControl) {
            ctrl.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (syncLock) return
                    ctrl.valueText.text = p.toString()
                    applyChannelsToColor()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            ctrl.minusBtn.setOnClickListener {
                ctrl.seekBar.progress = (ctrl.seekBar.progress - 1).coerceAtLeast(0)
            }
            ctrl.plusBtn.setOnClickListener {
                ctrl.seekBar.progress = (ctrl.seekBar.progress + 1).coerceAtMost(ctrl.seekBar.max)
            }
        }

        bindChannelListeners(ch1)
        bindChannelListeners(ch2)
        bindChannelListeners(ch3)

        hsbTab.setOnClickListener {
            modeHsb = true
            syncControlsFromColor(currentColor)
        }
        rgbTab.setOnClickListener {
            modeHsb = false
            syncControlsFromColor(currentColor)
        }

        palette.forEach { preset ->
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(preset)
                    setStroke(dp(1), Color.parseColor("#6E7794"))
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(22), 1f).apply {
                    marginEnd = dp(3)
                }
                setOnClickListener {
                    currentColor = preset
                    syncControlsFromColor(currentColor)
                }
            }
            quickSwatchesRow.addView(dot)
        }

        swatchStripButton.setOnClickListener {
            quickSwatchesRow.visibility = if (quickSwatchesRow.visibility == View.VISIBLE) {
                View.GONE
            } else {
                View.VISIBLE
            }
        }

        syncControlsFromColor(currentColor)
    }

    private fun toggleLayersPanel() {
        val show = layersPanel.visibility != View.VISIBLE
        if (show) {
            colorSheet.visibility = View.GONE
            captionSheet.visibility = View.GONE
        }
        layersPanel.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            refreshLayersPanel()
        }
        refreshLayersToggleState()
    }

    private fun refreshLayersToggleState() {
        val isOpen = layersPanel.visibility == View.VISIBLE
        layersToggleButton.backgroundTintList = ColorStateList.valueOf(
            if (isOpen) Color.parseColor("#7C3AED") else Color.parseColor("#262B3A")
        )
        layersToggleButton.imageTintList = ColorStateList.valueOf(
            if (isOpen) Color.WHITE else Color.parseColor("#D8DDF0")
        )
    }

    private fun buildBrushSubBar(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(2), dp(14), dp(6))

            val styleRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(4)
                }
            }

            val styles = listOf(
                BrushStyle.PEN to "Pen",
                BrushStyle.MARKER to "Marker",
                BrushStyle.AIRBRUSH to "Airbrush"
            )
            styles.forEachIndexed { i, (style, label) ->
                val btn = Button(this@MainActivity).apply {
                    text = label
                    textSize = 11f
                    isAllCaps = false
                    maxLines = 1
                    minimumWidth = 0
                    minWidth = 0
                    minimumHeight = 0
                    minHeight = 0
                    setPadding(dp(8), 0, dp(8), 0)
                    layoutParams = LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                        if (i < styles.lastIndex) marginEnd = dp(6)
                    }
                    setOnClickListener {
                        selectBrushStyle(style)
                    }
                }
                brushStyleButtons[style] = btn
                styleRow.addView(btn)
            }
            addView(styleRow)

            val smoothRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            smoothLabel = TextView(this@MainActivity).apply {
                text = "Smooth: 55%"
                textSize = 11f
                setTextColor(Color.parseColor("#C5CCE0"))
            }
            smoothRow.addView(smoothLabel, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))

            smoothRow.addView(SeekBar(this@MainActivity).apply {
                max = 90
                progress = 55
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        smoothLabel.text = "Smooth: $p%"
                        editor.setStrokeSmoothing(p / 100f)
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(smoothRow)
        }

    private fun selectBrushStyle(style: BrushStyle) {
        selectedBrushStyle = style
        editor.setBrushStyle(style)
        brushStyleButtons.forEach { (item, btn) ->
            val active = item == style
            btn.backgroundTintList = ColorStateList.valueOf(
                if (active) Color.parseColor("#7C3AED") else Color.parseColor("#262B3A")
            )
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#C5CCE0"))
        }
    }

    private fun buildLayersPanel(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(14).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#E81B1F2B"))
                setStroke(dp(1), Color.parseColor("#353C52"))
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))

            val topBar = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
            }

            topBar.addView(Button(this@MainActivity).apply {
                text = "+"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2A3042"))
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    editor.addBlankPaintLayer()
                }
            })

            topBar.addView(Button(this@MainActivity).apply {
                text = "Del"
                textSize = 11f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2A3042"))
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    editor.deleteActiveLayer()
                }
            })

            topBar.addView(Button(this@MainActivity).apply {
                text = "×"
                textSize = 14f
                setTextColor(Color.parseColor("#C5CCE0"))
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#222736"))
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                setOnClickListener {
                    visibility = View.GONE
                    refreshLayersToggleState()
                }
            })

            addView(topBar)

            val scroll = ScrollView(this@MainActivity).apply {
                isVerticalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }
            layersListContainer = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            scroll.addView(layersListContainer)
            addView(scroll)

            val bottomControls = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(2))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(Color.parseColor("#131620"))
                }
            }

            opacityLabel = TextView(this@MainActivity).apply {
                text = "Opacity: 100%"
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(dp(4), 0, dp(4), dp(2))
            }
            bottomControls.addView(opacityLabel)

            opacitySeekBar = SeekBar(this@MainActivity).apply {
                max = 100
                progress = 100
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        if (isUpdatingOpacityUi) return
                        opacityLabel.text = "Opacity: $p%"
                        editor.setActiveLayerOpacity(p / 100f)
                    }

                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            bottomControls.addView(opacitySeekBar)
            addView(bottomControls)
        }

    private fun refreshLayersPanel() {
        layersListContainer.removeAllViews()
        val items = editor.getLayerStackTopToBottom()
        val activeIdx = editor.activeLayerIndex

        isUpdatingOpacityUi = true
        val activeOpacityPct = ((editor.getActiveLayerOpacity() ?: 1f) * 100f).toInt().coerceIn(0, 100)
        opacitySeekBar.progress = activeOpacityPct
        opacityLabel.text = "Opacity: $activeOpacityPct%"
        isUpdatingOpacityUi = false

        if (items.isEmpty()) {
            layersListContainer.addView(TextView(this).apply {
                text = "No layers"
                textSize = 12f
                setTextColor(Color.parseColor("#8D96B2"))
                setPadding(dp(6), dp(12), dp(6), dp(12))
            })
            return
        }

        items.forEach { info ->
            val isSelected = info.index == activeIdx
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(if (isSelected) Color.parseColor("#352B52") else Color.parseColor("#242938"))
                    setStroke(
                        if (isSelected) dp(2) else dp(1),
                        if (isSelected) Color.parseColor("#9F67FF") else Color.parseColor("#343B50")
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
                setOnClickListener {
                    editor.selectLayer(info.index)
                }
            }

            val eyeBtn = TextView(this).apply {
                text = if (info.visible) "👁" else "—"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (info.visible) Color.WHITE else Color.parseColor("#6F7791"))
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(36))
                setOnClickListener {
                    editor.toggleLayerVisibility(info.index)
                }
            }
            card.addView(eyeBtn)

            val thumbBox = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(6).toFloat()
                    setColor(Color.WHITE)
                }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                    marginEnd = dp(8)
                }
            }
            thumbBox.addView(ImageView(this).apply {
                setImageBitmap(info.thumbnail)
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = if (info.visible) 1f else 0.35f
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            card.addView(thumbBox)

            val metaCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            metaCol.addView(TextView(this).apply {
                text = info.title
                textSize = 12f
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(Color.WHITE)
            })
            metaCol.addView(TextView(this).apply {
                text = "${(info.opacity * 100f).toInt()}%"
                textSize = 10f
                setTextColor(Color.parseColor("#A7B0CA"))
            })
            card.addView(metaCol)

            layersListContainer.addView(card)
        }
    }

    private fun openCaptionSheet(
        editingIndex: Int?,
        initialText: String,
        initialColor: Int,
        initialScale: Float
    ) {
        colorSheet.visibility = View.GONE
        var activeColor: Int = initialColor
        var activeScale: Float = initialScale.coerceIn(0.5f, 2.0f)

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
                    val nextScale: Float = (p + 50) / 100f
                    activeScale = nextScale
                    scaleLabel.text = "Scale: ${(nextScale * 100f).toInt()}%"
                    previewText.textSize = 18f * nextScale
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
        activeColorButton.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(newColor)
            setStroke(dp(2), Color.WHITE)
        }
    }

    private fun selectTool(tool: EditorTool) {
        selectedTool = tool
        editor.setTool(tool)
        brushSubBar.visibility = if (tool == EditorTool.BRUSH || tool == EditorTool.ERASER) {
            View.VISIBLE
        } else {
            View.GONE
        }
        toolButtons.forEach { (mode, button) ->
            val isActive = mode == tool
            button.backgroundTintList = ColorStateList.valueOf(
                if (isActive) Color.parseColor("#7C3AED") else Color.parseColor("#262B3A")
            )
            button.imageTintList = ColorStateList.valueOf(
                if (isActive) Color.WHITE else Color.parseColor("#D8DDF0")
            )
        }
    }

    private fun iconOnlyButton(
        iconResId: Int,
        contentDesc: String,
        action: () -> Unit
    ): ImageButton =
        ImageButton(this).apply {
            contentDescription = contentDesc
            setImageResource(iconResId)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            imageTintList = ColorStateList.valueOf(Color.parseColor("#D8DDF0"))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.WHITE)
            }
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#262B3A"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(42)).apply {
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

private class ColorWheelDiamondView(context: android.content.Context) : View(context) {
    var onColorChanged: ((Int) -> Unit)? = null

    private var hue = 0f
    private var sat = 1f
    private var valBrightness = 1f

    private enum class DragZone { NONE, RING, DIAMOND }
    private var dragZone = DragZone.NONE

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val diamondPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cachedSize = 0
    private var cachedHue = -1f
    private var diamondBitmap: Bitmap? = null

    fun setHsv(h: Float, s: Float, v: Float) {
        hue = ((h % 360f) + 360f) % 360f
        sat = s.coerceIn(0f, 1f)
        valBrightness = v.coerceIn(0f, 1f)
        invalidate()
    }

    private fun buildDiamondBitmap(sidePx: Int, hueDeg: Float): Bitmap {
        val s = sidePx.coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pureHue = Color.HSVToColor(floatArrayOf(hueDeg, 1f, 1f))

        val satGrad = LinearGradient(
            0f, 0f, s.toFloat(), 0f,
            Color.WHITE, pureHue,
            Shader.TileMode.CLAMP
        )
        diamondPaint.shader = satGrad
        canvas.drawRect(0f, 0f, s.toFloat(), s.toFloat(), diamondPaint)

        val valGrad = LinearGradient(
            0f, 0f, 0f, s.toFloat(),
            Color.TRANSPARENT, Color.BLACK,
            Shader.TileMode.CLAMP
        )
        diamondPaint.shader = valGrad
        canvas.drawRect(0f, 0f, s.toFloat(), s.toFloat(), diamondPaint)
        diamondPaint.shader = null
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val size = min(width, height)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val outerR = size * 0.46f
        val ringThickness = size * 0.11f
        val midRingR = outerR - ringThickness * 0.5f
        val innerR = outerR - ringThickness

        val sweepColors = intArrayOf(
            Color.RED,
            Color.YELLOW,
            Color.GREEN,
            Color.CYAN,
            Color.BLUE,
            Color.MAGENTA,
            Color.RED
        )
        val sweep = SweepGradient(cx, cy, sweepColors, null)
        ringPaint.shader = sweep
        ringPaint.strokeWidth = ringThickness
        canvas.drawCircle(cx, cy, midRingR, ringPaint)
        ringPaint.shader = null

        val diamondHalfDiag = innerR * 0.88f
        val squareSide = (diamondHalfDiag * 1.38f).toInt().coerceAtLeast(16)
        if (squareSide != cachedSize || hue != cachedHue || diamondBitmap == null) {
            diamondBitmap?.recycle()
            diamondBitmap = buildDiamondBitmap(squareSide, hue)
            cachedSize = squareSide
            cachedHue = hue
        }

        val dBmp = diamondBitmap
        if (dBmp != null) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(45f)
            val dest = RectF(-squareSide * 0.5f, -squareSide * 0.5f, squareSide * 0.5f, squareSide * 0.5f)
            canvas.drawBitmap(dBmp, null, dest, null)
            canvas.restore()
        }

        val hueRad = Math.toRadians(hue.toDouble())
        val hCursorX = cx + cos(hueRad).toFloat() * midRingR
        val hCursorY = cy + sin(hueRad).toFloat() * midRingR

        cursorPaint.style = Paint.Style.STROKE
        cursorPaint.strokeWidth = 4f
        cursorPaint.color = Color.WHITE
        canvas.drawCircle(hCursorX, hCursorY, ringThickness * 0.44f, cursorPaint)
        cursorPaint.strokeWidth = 2f
        cursorPaint.color = Color.BLACK
        canvas.drawCircle(hCursorX, hCursorY, ringThickness * 0.44f + 2f, cursorPaint)

        val localX = (sat - 0.5f) * squareSide
        val localY = ((1f - valBrightness) - 0.5f) * squareSide
        val r45 = Math.toRadians(45.0)
        val c45 = cos(r45).toFloat()
        val s45 = sin(r45).toFloat()
        val svCursorX = cx + (localX * c45 - localY * s45)
        val svCursorY = cy + (localX * s45 + localY * c45)

        val currentCol = Color.HSVToColor(floatArrayOf(hue, sat, valBrightness))
        cursorPaint.style = Paint.Style.FILL
        cursorPaint.color = currentCol
        canvas.drawCircle(svCursorX, svCursorY, 9f, cursorPaint)

        cursorPaint.style = Paint.Style.STROKE
        cursorPaint.strokeWidth = 3f
        cursorPaint.color = Color.WHITE
        canvas.drawCircle(svCursorX, svCursorY, 9f, cursorPaint)
        cursorPaint.strokeWidth = 1.5f
        cursorPaint.color = Color.BLACK
        canvas.drawCircle(svCursorX, svCursorY, 10.5f, cursorPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width <= 0 || height <= 0) return true
        val size = min(width, height)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val outerR = size * 0.46f
        val ringThickness = size * 0.11f
        val innerR = outerR - ringThickness
        val squareSide = (innerR * 0.88f * 1.38f).coerceAtLeast(16f)

        val dx = event.x - cx
        val dy = event.y - cy
        val dist = hypot(dx, dy)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragZone = if (dist >= innerR * 0.92f) DragZone.RING else DragZone.DIAMOND
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragZone = DragZone.NONE
                return true
            }
        }

        if (dragZone == DragZone.RING) {
            val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            hue = ((deg % 360f) + 360f) % 360f
        } else if (dragZone == DragZone.DIAMOND) {
            val rNeg45 = Math.toRadians(-45.0)
            val c = cos(rNeg45).toFloat()
            val s = sin(rNeg45).toFloat()
            val rotX = dx * c - dy * s
            val rotY = dx * s + dy * c
            val halfSide = squareSide * 0.5f
            sat = ((rotX + halfSide) / squareSide).coerceIn(0f, 1f)
            valBrightness = (1f - ((rotY + halfSide) / squareSide)).coerceIn(0f, 1f)
        }

        invalidate()
        onColorChanged?.invoke(Color.HSVToColor(floatArrayOf(hue, sat, valBrightness)))
        return true
    }
}

enum class EditorTool { MOVE, BRUSH, ERASER, EYEDROPPER }
enum class BrushStyle { PEN, MARKER, AIRBRUSH }

data class LayerCardInfo(
    val index: Int,
    val title: String,
    val visible: Boolean,
    val opacity: Float,
    val thumbnail: Bitmap
)

private sealed interface CanvasElement {
    var visible: Boolean
    var opacity: Float
    fun cloneItem(): CanvasElement
}

private data class ImageLayer(
    var bitmap: Bitmap,
    val originalBitmap: Bitmap,
    var xRatio: Float,
    var yRatio: Float,
    var userScale: Float = 1.0f,
    var rotationDeg: Float = 0f,
    override var visible: Boolean = true,
    override var opacity: Float = 1.0f,
    val label: String = "Photo"
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy(
        bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true),
        originalBitmap = originalBitmap.copy(Bitmap.Config.ARGB_8888, true)
    )
}

private data class PaintLayer(
    var bitmap: Bitmap,
    override var visible: Boolean = true,
    override var opacity: Float = 1.0f,
    val label: String = "Draw"
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy(
        bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    )
}

private data class CaptionItem(
    var text: String,
    var color: Int,
    var xRatio: Float,
    var yRatio: Float,
    var scale: Float = 1.0f,
    override var visible: Boolean = true,
    override var opacity: Float = 1.0f
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy()
}

class MemeCanvasView(context: android.content.Context) : View(context) {
    var onCaptionTap: ((Int, String, Int, Float) -> Unit)? = null
    var onColorSampled: ((Int, Boolean) -> Unit)? = null
    var onLayersChanged: (() -> Unit)? = null

    private val elements = mutableListOf<CanvasElement>()
    private val undoStack = mutableListOf<List<CanvasElement>>()
    private val redoStack = mutableListOf<List<CanvasElement>>()

    private var tool = EditorTool.MOVE
    private var brushStyle = BrushStyle.PEN
    private var color = Color.RED
    private var brushSize = 18f
    private var strokeSmoothing = 0.55f

    var activeLayerIndex: Int? = null
        private set

    private var draggedCaptionIndex: Int? = null
    private var draggedImageIndex: Int? = null

    private var activeStrokeTargetIndex: Int? = null
    private var activeStrokeIsImage = false
    private var strokeBuffer: Bitmap? = null
    private var strokeBufferCanvas: Canvas? = null
    private var strokeAlpha = 255
    private var strokeBlurRadius = 0f

    private var smoothedX = 0f
    private var smoothedY = 0f
    private var prevMidX = 0f
    private var prevMidY = 0f
    private var strokePath = Path()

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

    private val imageDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val strokeCommitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
    }

    private fun createBlankCanvasBitmap(): Bitmap {
        val w = maxOf(width, 720)
        val h = maxOf(height, 720)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(true)
        }
    }

    fun addBlankPaintLayer() {
        saveState()
        val paintCount = elements.count { it is PaintLayer } + 1
        elements.add(
            PaintLayer(
                bitmap = createBlankCanvasBitmap(),
                label = "Layer $paintCount"
            )
        )
        activeLayerIndex = elements.lastIndex
        onLayersChanged?.invoke()
        invalidate()
    }

    fun selectLayer(index: Int) {
        if (index in elements.indices) {
            activeLayerIndex = index
            onLayersChanged?.invoke()
            invalidate()
        }
    }

    fun toggleLayerVisibility(index: Int) {
        val item = elements.getOrNull(index) ?: return
        saveState()
        item.visible = !item.visible
        onLayersChanged?.invoke()
        invalidate()
    }

    fun setActiveLayerOpacity(opacity: Float) {
        val idx = activeLayerIndex ?: return
        val item = elements.getOrNull(idx) ?: return
        item.opacity = opacity.coerceIn(0f, 1f)
        onLayersChanged?.invoke()
        invalidate()
    }

    fun getActiveLayerOpacity(): Float? =
        activeLayerIndex?.let { elements.getOrNull(it)?.opacity }

    fun deleteActiveLayer() {
        val idx = activeLayerIndex ?: return
        if (idx in elements.indices) {
            saveState()
            elements.removeAt(idx)
            activeLayerIndex = elements.indices.lastOrNull()
            onLayersChanged?.invoke()
            invalidate()
        }
    }

    fun getLayerStackTopToBottom(): List<LayerCardInfo> {
        var photoCounter = 0
        var paintCounter = 0
        var textCounter = 0
        val baseTitles = elements.map { item ->
            when (item) {
                is ImageLayer -> {
                    photoCounter += 1
                    "Photo $photoCounter"
                }
                is PaintLayer -> {
                    paintCounter += 1
                    item.label.ifBlank { "Draw $paintCounter" }
                }
                is CaptionItem -> {
                    textCounter += 1
                    "Text $textCounter"
                }
            }
        }
        return elements.indices.reversed().map { idx ->
            val item = elements[idx]
            val thumb = when (item) {
                is ImageLayer -> Bitmap.createScaledBitmap(item.bitmap, 64, 64, true)
                is PaintLayer -> {
                    val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                    val c = Canvas(b)
                    c.drawColor(Color.WHITE)
                    c.drawBitmap(
                        item.bitmap,
                        Rect(0, 0, item.bitmap.width, item.bitmap.height),
                        RectF(0f, 0f, 64f, 64f),
                        imageDrawPaint
                    )
                    b
                }
                is CaptionItem -> {
                    val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                    val c = Canvas(b)
                    c.drawColor(Color.parseColor("#2A2F40"))
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.color
                        textSize = 24f
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.DEFAULT_BOLD
                    }
                    c.drawText("T", 32f, 40f, tp)
                    b
                }
            }
            LayerCardInfo(
                index = idx,
                title = baseTitles[idx],
                visible = item.visible,
                opacity = item.opacity,
                thumbnail = thumb
            )
        }
    }

    fun setTool(value: EditorTool) {
        tool = value
        if (value != EditorTool.EYEDROPPER) {
            isSamplingColor = false
        }
        invalidate()
    }

    fun setBrushStyle(style: BrushStyle) {
        brushStyle = style
    }

    fun setColor(value: Int) {
        color = value
    }

    fun setBrushSize(value: Float) {
        brushSize = value.coerceIn(2f, 120f)
    }

    fun setStrokeSmoothing(value: Float) {
        strokeSmoothing = value.coerceIn(0f, 0.9f)
    }

    private fun snapshot(): List<CanvasElement> = elements.map { it.cloneItem() }

    private fun saveState() {
        undoStack.add(snapshot())
        if (undoStack.size > 25) undoStack.removeAt(0)
        redoStack.clear()
    }

    // FIXED: Explicitly handle the nullable activeLayerIndex.
    private fun syncActiveAfterHistory() {
        if (activeLayerIndex == null || activeLayerIndex !in elements.indices) {
            activeLayerIndex = elements.indices.lastOrNull()
        }
        onLayersChanged?.invoke()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(snapshot())
            elements.clear()
            elements.addAll(undoStack.removeAt(undoStack.lastIndex))
            syncActiveAfterHistory()
            invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(snapshot())
            elements.clear()
            elements.addAll(redoStack.removeAt(redoStack.lastIndex))
            syncActiveAfterHistory()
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
        val mutableMain = scaled.copy(Bitmap.Config.ARGB_8888, true).apply {
            setHasAlpha(true)
        }
        val mutableBackup = scaled.copy(Bitmap.Config.ARGB_8888, true).apply {
            setHasAlpha(true)
        }

        val existingImages = elements.count { it is ImageLayer }
        val shift = ((existingImages % 4) - 1.5f) * 0.05f
        elements.add(
            ImageLayer(
                bitmap = mutableMain,
                originalBitmap = mutableBackup,
                xRatio = (0.5f + shift).coerceIn(0.2f, 0.8f),
                yRatio = (0.5f + shift).coerceIn(0.2f, 0.8f),
                userScale = 0.85f,
                rotationDeg = 0f
            )
        )
        activeLayerIndex = elements.lastIndex
        onLayersChanged?.invoke()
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
        onLayersChanged?.invoke()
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
            syncActiveAfterHistory()
            invalidate()
        }
    }

    fun clearArtwork() {
        saveState()
        elements.clear()
        activeLayerIndex = null
        onLayersChanged?.invoke()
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

    private fun beginStrokeSession(targetIdx: Int, isImage: Boolean, startX: Float, startY: Float) {
        activeStrokeTargetIndex = targetIdx
        activeStrokeIsImage = isImage

        val targetW: Int
        val targetH: Int
        val mappedStartX: Float
        val mappedStartY: Float
        val scaleToTarget: Float

        if (isImage) {
            val imgLayer = elements[targetIdx] as ImageLayer
            targetW = imgLayer.bitmap.width
            targetH = imgLayer.bitmap.height
            val pt = viewToBitmapPoint(imgLayer, startX, startY)
            mappedStartX = pt?.get(0) ?: (targetW * 0.5f)
            mappedStartY = pt?.get(1) ?: (targetH * 0.5f)
            val m = imageMetrics(imgLayer)
            scaleToTarget = (1f / m.totalScale).coerceAtLeast(0.1f)
        } else {
            val pLayer = elements[targetIdx] as PaintLayer
            targetW = pLayer.bitmap.width
            targetH = pLayer.bitmap.height
            val vw = maxOf(width, 1).toFloat()
            val vh = maxOf(height, 1).toFloat()
            mappedStartX = (startX / vw) * targetW
            mappedStartY = (startY / vh) * targetH
            scaleToTarget = (targetW.toFloat() / maxOf(width, 1).toFloat()).coerceAtLeast(0.1f)
        }

        val buf = Bitmap.createBitmap(targetW.coerceAtLeast(1), targetH.coerceAtLeast(1), Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(true)
        }
        strokeBuffer = buf
        strokeBufferCanvas = Canvas(buf)

        val baseStrokeWidth = (brushSize * scaleToTarget).coerceAtLeast(1.5f)
        if (tool == EditorTool.ERASER) {
            strokeAlpha = 255
            strokeBlurRadius = baseStrokeWidth * 0.15f
            strokePaint.xfermode = null
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = baseStrokeWidth
            strokePaint.maskFilter = if (strokeBlurRadius > 0.5f) {
                BlurMaskFilter(strokeBlurRadius, BlurMaskFilter.Blur.NORMAL)
            } else {
                null
            }
        } else {
            when (brushStyle) {
                BrushStyle.PEN -> {
                    strokeAlpha = 255
                    strokeBlurRadius = 0f
                    strokePaint.xfermode = null
                    strokePaint.color = this@MemeCanvasView.color
                    strokePaint.strokeWidth = baseStrokeWidth
                    strokePaint.maskFilter = null
                }
                BrushStyle.MARKER -> {
                    strokeAlpha = 135
                    strokeBlurRadius = baseStrokeWidth * 0.12f
                    strokePaint.xfermode = null
                    strokePaint.color = this@MemeCanvasView.color
                    strokePaint.strokeWidth = baseStrokeWidth * 1.35f
                    strokePaint.maskFilter = if (strokeBlurRadius > 0.5f) {
                        BlurMaskFilter(strokeBlurRadius, BlurMaskFilter.Blur.NORMAL)
                    } else {
                        null
                    }
                }
                BrushStyle.AIRBRUSH -> {
                    strokeAlpha = 78
                    strokeBlurRadius = baseStrokeWidth * 0.65f
                    strokePaint.xfermode = null
                    strokePaint.color = this@MemeCanvasView.color
                    strokePaint.strokeWidth = baseStrokeWidth * 1.45f
                    strokePaint.maskFilter = if (strokeBlurRadius > 0.5f) {
                        BlurMaskFilter(strokeBlurRadius, BlurMaskFilter.Blur.NORMAL)
                    } else {
                        null
                    }
                }
            }
        }

        smoothedX = mappedStartX
        smoothedY = mappedStartY
        prevMidX = mappedStartX
        prevMidY = mappedStartY

        strokePath = Path().apply {
            moveTo(mappedStartX, mappedStartY)
            lineTo(mappedStartX + 0.01f, mappedStartY + 0.01f)
        }
        strokeBufferCanvas?.drawPath(strokePath, strokePaint)
        strokePath.reset()
        strokePath.moveTo(mappedStartX, mappedStartY)
    }

    private fun appendStrokePoint(rawVx: Float, rawVy: Float) {
        val idx = activeStrokeTargetIndex ?: return
        val bufCanvas = strokeBufferCanvas ?: return

        val tx: Float
        val ty: Float
        if (activeStrokeIsImage) {
            val imgLayer = elements.getOrNull(idx) as? ImageLayer ?: return
            val pt = viewToBitmapPoint(imgLayer, rawVx, rawVy) ?: return
            tx = pt[0]
            ty = pt[1]
        } else {
            val pLayer = elements.getOrNull(idx) as? PaintLayer ?: return
            val vw = maxOf(width, 1).toFloat()
            val vh = maxOf(height, 1).toFloat()
            tx = (rawVx / vw) * pLayer.bitmap.width
            ty = (rawVy / vh) * pLayer.bitmap.height
        }

        val alphaFollow = (1f - strokeSmoothing).coerceIn(0.1f, 1.0f)
        smoothedX += (tx - smoothedX) * alphaFollow
        smoothedY += (ty - smoothedY) * alphaFollow

        val midX = (prevMidX + smoothedX) * 0.5f
        val midY = (prevMidY + smoothedY) * 0.5f

        strokePath.quadTo(prevMidX, prevMidY, midX, midY)
        bufCanvas.drawPath(strokePath, strokePaint)
        strokePath.reset()
        strokePath.moveTo(midX, midY)

        prevMidX = midX
        prevMidY = midY
    }

    private fun finishStrokeSession(commitToLayer: Boolean) {
        val idx = activeStrokeTargetIndex
        val buf = strokeBuffer

        if (commitToLayer && idx != null && buf != null) {
            if (activeStrokeIsImage) {
                val imgLayer = elements.getOrNull(idx) as? ImageLayer
                if (imgLayer != null) {
                    val targetCanvas = Canvas(imgLayer.bitmap)
                    if (tool == EditorTool.ERASER) {
                        strokeCommitPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                        strokeCommitPaint.alpha = 255
                    } else {
                        strokeCommitPaint.xfermode = null
                        strokeCommitPaint.alpha = strokeAlpha
                    }
                    targetCanvas.drawBitmap(buf, 0f, 0f, strokeCommitPaint)
                    strokeCommitPaint.xfermode = null
                    strokeCommitPaint.alpha = 255
                }
            } else {
                val pLayer = elements.getOrNull(idx) as? PaintLayer
                if (pLayer != null) {
                    val targetCanvas = Canvas(pLayer.bitmap)
                    if (tool == EditorTool.ERASER) {
                        strokeCommitPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                        strokeCommitPaint.alpha = 255
                    } else {
                        strokeCommitPaint.xfermode = null
                        strokeCommitPaint.alpha = strokeAlpha
                    }
                    targetCanvas.drawBitmap(buf, 0f, 0f, strokeCommitPaint)
                    strokeCommitPaint.xfermode = null
                    strokeCommitPaint.alpha = 255
                }
            }
        }

        buf?.recycle()
        strokeBuffer = null
        strokeBufferCanvas = null
        activeStrokeTargetIndex = null
        activeStrokeIsImage = false
        strokePath.reset()
    }

    private fun renderArtwork(canvas: Canvas, includeSelectionGuides: Boolean) {
        canvas.drawColor(Color.WHITE)
        elements.forEachIndexed { idx, item ->
            if (!item.visible) return@forEachIndexed
            val isLiveStrokeTarget = strokeBuffer != null && idx == activeStrokeTargetIndex
            when (item) {
                is ImageLayer -> {
                    drawImageLayer(
                        canvas = canvas,
                        layer = item,
                        liveStrokeBitmap = if (isLiveStrokeTarget && activeStrokeIsImage) strokeBuffer else null
                    )
                    if (includeSelectionGuides && idx == activeLayerIndex) {
                        drawImageSelectionOutline(canvas, item)
                    }
                }
                is PaintLayer -> drawPaintLayer(
                    canvas = canvas,
                    layer = item,
                    liveStrokeBitmap = if (isLiveStrokeTarget && !activeStrokeIsImage) strokeBuffer else null
                )
                is CaptionItem -> drawCaption(canvas, item)
            }
        }
    }

    private fun drawPaintLayer(canvas: Canvas, layer: PaintLayer, liveStrokeBitmap: Bitmap?) {
        if (width <= 0 || height <= 0) return
        val alphaInt = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
        val srcRect = Rect(0, 0, layer.bitmap.width, layer.bitmap.height)
        val dstRect = RectF(0f, 0f, width.toFloat(), height.toFloat())

        imageDrawPaint.alpha = alphaInt
        canvas.drawBitmap(layer.bitmap, srcRect, dstRect, imageDrawPaint)

        if (liveStrokeBitmap != null) {
            if (tool == EditorTool.ERASER) {
                strokeCommitPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                strokeCommitPaint.alpha = alphaInt
            } else {
                strokeCommitPaint.xfermode = null
                strokeCommitPaint.alpha = ((strokeAlpha / 255f) * (alphaInt / 255f) * 255f).toInt().coerceIn(0, 255)
            }
            canvas.drawBitmap(liveStrokeBitmap, srcRect, dstRect, strokeCommitPaint)
            strokeCommitPaint.xfermode = null
            strokeCommitPaint.alpha = 255
        }
        imageDrawPaint.alpha = 255
    }

    private fun drawImageLayer(canvas: Canvas, layer: ImageLayer, liveStrokeBitmap: Bitmap?) {
        if (width <= 0 || height <= 0) return
        val m = imageMetrics(layer)
        val alphaInt = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
        val matrix = Matrix().apply {
            postTranslate(-layer.bitmap.width * 0.5f, -layer.bitmap.height * 0.5f)
            postScale(m.totalScale, m.totalScale)
            postRotate(layer.rotationDeg)
            postTranslate(m.cx, m.cy)
        }
        imageDrawPaint.alpha = alphaInt
        canvas.drawBitmap(layer.bitmap, matrix, imageDrawPaint)

        if (liveStrokeBitmap != null) {
            if (tool == EditorTool.ERASER) {
                strokeCommitPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                strokeCommitPaint.alpha = alphaInt
            } else {
                strokeCommitPaint.xfermode = null
                strokeCommitPaint.alpha = ((strokeAlpha / 255f) * (alphaInt / 255f) * 255f).toInt().coerceIn(0, 255)
            }
            canvas.drawBitmap(liveStrokeBitmap, matrix, strokeCommitPaint)
            strokeCommitPaint.xfermode = null
            strokeCommitPaint.alpha = 255
        }
        imageDrawPaint.alpha = 255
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
        val alphaInt = (caption.opacity.coerceIn(0f, 1f) * 255f).toInt()

        paint.xfermode = null
        paint.alpha = alphaInt
        paint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = textSizePx

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = (textSizePx * 0.14f).coerceAtLeast(5f)
        paint.color = Color.argb(alphaInt, 0, 0, 0)
        canvas.drawText(caption.text, cx, cy, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(
            alphaInt,
            Color.red(caption.color),
            Color.green(caption.color),
            Color.blue(caption.color)
        )
        canvas.drawText(caption.text, cx, cy, paint)
        paint.textAlign = Paint.Align.LEFT
        paint.alpha = 255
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
            if (item.visible && item is CaptionItem && captionBounds(item).contains(x, y)) {
                return i
            }
        }
        return null
    }

    private fun hitTestImageIndex(x: Float, y: Float): Int? {
        if (width <= 0 || height <= 0) return null
        for (i in elements.indices.reversed()) {
            val item = elements[i]
            if (item.visible && item is ImageLayer && isPointInsideImage(item, x, y)) {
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
                    finishStrokeSession(commitToLayer = false)

                    val activeElem = activeLayerIndex?.let { elements.getOrNull(it) }
                    if (activeElem != null && !activeElem.visible) {
                        return true
                    }

                    if (activeElem is ImageLayer) {
                        saveState()
                        beginStrokeSession(activeLayerIndex!!, isImage = true, startX = x, startY = y)
                        invalidate()
                        return true
                    }

                    if (activeElem is PaintLayer) {
                        saveState()
                        beginStrokeSession(activeLayerIndex!!, isImage = false, startX = x, startY = y)
                        invalidate()
                        return true
                    }

                    val hitImgIdx = hitTestImageIndex(x, y)
                    if (hitImgIdx != null) {
                        saveState()
                        activeLayerIndex = hitImgIdx
                        onLayersChanged?.invoke()
                        beginStrokeSession(hitImgIdx, isImage = true, startX = x, startY = y)
                        invalidate()
                        return true
                    }

                    saveState()
                    val paintCount = elements.count { it is PaintLayer } + 1
                    val newPaintLayer = PaintLayer(
                        bitmap = createBlankCanvasBitmap(),
                        label = "Layer $paintCount"
                    )
                    elements.add(newPaintLayer)
                    activeLayerIndex = elements.lastIndex
                    onLayersChanged?.invoke()
                    beginStrokeSession(elements.lastIndex, isImage = false, startX = x, startY = y)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (activeStrokeTargetIndex != null) {
                        for (h in 0 until event.historySize) {
                            appendStrokePoint(event.getHistoricalX(h), event.getHistoricalY(h))
                        }
                        appendStrokePoint(x, y)
                        invalidate()
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (activeStrokeTargetIndex != null) {
                        appendStrokePoint(x, y)
                        finishStrokeSession(commitToLayer = true)
                        onLayersChanged?.invoke()
                        invalidate()
                    }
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
                    activeLayerIndex = touchedCaption
                    draggedCaptionIndex = touchedCaption
                    onLayersChanged?.invoke()
                    invalidate()
                    return true
                }

                val touchedImage = hitTestImageIndex(x, y)
                if (touchedImage != null) {
                    saveState()
                    activeLayerIndex = touchedImage
                    draggedImageIndex = touchedImage
                    onLayersChanged?.invoke()
                    val layer = elements[touchedImage] as ImageLayer
                    dragOffsetX = x - (width * layer.xRatio)
                    dragOffsetY = y - (height * layer.yRatio)
                    invalidate()
                    return true
                }

                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val imgIdx = draggedImageIndex ?: activeLayerIndex
                val imgLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && imgLayer.visible && event.pointerCount >= 2) {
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
                if (caption != null && caption.visible && width > 0 && height > 0) {
                    caption.xRatio = (x / width).coerceIn(0.08f, 0.92f)
                    caption.yRatio = (y / height).coerceIn(0.08f, 0.92f)
                    invalidate()
                    return true
                }

                val imgIdx = draggedImageIndex
                val imgLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && imgLayer.visible && width > 0 && height > 0) {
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