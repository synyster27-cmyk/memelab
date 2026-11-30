package com.memelab.editor

import android.app.AlertDialog
import android.content.ContentValues
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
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
import kotlin.math.hypot
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private lateinit var editor: MemeCanvasView
    private lateinit var brushSizeLabel: TextView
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
    private var selectedTool = EditorTool.BRUSH

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try {
                contentResolver.openInputStream(it)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap != null) {
                        editor.addImage(bitmap)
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
        header.addView(pillButton("Undo", Color.parseColor("#262B3A")) { editor.undo() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(6)
            }
        })
        header.addView(pillButton("Redo", Color.parseColor("#262B3A")) { editor.redo() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(8)
            }
        })
        header.addView(pillButton("Export", accentPurple) { exportImage() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36))
        })
        root.addView(header)

        // Canvas Stage
        editor = MemeCanvasView(this).apply {
            setColor(selectedColor)
            setTool(selectedTool)
            onCaptionTap = { index, currentText, currentColor, currentScale ->
                showCaptionEditDialog(index, currentText, currentColor, currentScale)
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

        val stage = FrameLayout(this).apply {
            setBackgroundColor(stageDark)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(canvasCard, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        root.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom Controls Panel
        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surfaceDark)
            setPadding(0, dp(10), 0, dp(12))
        }

        // Brush Size Row
        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), dp(6))
        }

        brushSizeLabel = TextView(this).apply {
            text = "Size: 12px"
            textSize = 12f
            setTextColor(Color.parseColor("#C5CCE0"))
        }
        sizeRow.addView(brushSizeLabel, LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT))

        val seekBar = SeekBar(this).apply {
            max = 68
            progress = 10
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

        // Color Swatches Row (Drawing & Default Text Color)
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
                    selectedColor = hexColor
                    editor.setColor(hexColor)
                    refreshSwatchSelection()
                }
            }
            swatchViews.add(hexColor to swatch)
            colorRow.addView(swatch)
        }
        refreshSwatchSelection()
        colorScroll.addView(colorRow)
        bottomPanel.addView(colorScroll)

        // Single-Row Scrollable Tool Dock with Vector Icons
        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(12), dp(2), dp(12), dp(4))
            clipToPadding = false
        }
        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        toolRow.addView(toolActionButton("Image", R.drawable.ic_add_photo_plus) {
            imagePicker.launch("image/*")
        })
        toolRow.addView(toolActionButton("Text", R.drawable.ic_text) {
            showAddCaptionDialog()
        })

        val modeButtons = listOf(
            Triple(EditorTool.BRUSH, "Brush", R.drawable.ic_brush),
            Triple(EditorTool.MARKER, "Marker", R.drawable.ic_marker),
            Triple(EditorTool.ERASER, "Eraser", R.drawable.ic_eraser)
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
        })
        toolScroll.addView(toolRow)
        bottomPanel.addView(toolScroll)

        root.addView(bottomPanel)
        setContentView(root)

        selectTool(EditorTool.BRUSH)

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

    private fun buildDialogColorPicker(
        initialColor: Int,
        onColorPicked: (Int) -> Unit
    ): View {
        var activeColor = initialColor
        val items = mutableListOf<Pair<Int, View>>()

        fun updateDots() {
            items.forEach { (hexColor, dot) ->
                val isSelected = hexColor == activeColor
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(hexColor)
                    setStroke(
                        if (isSelected) dp(3) else dp(1),
                        if (isSelected) Color.WHITE else Color.parseColor("#555D75")
                    )
                }
                dot.scaleX = if (isSelected) 1.15f else 1.0f
                dot.scaleY = if (isSelected) 1.15f else 1.0f
            }
        }

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        wrapper.addView(TextView(this).apply {
            text = "Text Color"
            textSize = 12f
            setPadding(0, 0, 0, dp(6))
        })

        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        palette.forEach { hexColor ->
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    activeColor = hexColor
                    onColorPicked(hexColor)
                    updateDots()
                }
            }
            items.add(hexColor to dot)
            row.addView(dot)
        }
        updateDots()
        scroll.addView(row)
        wrapper.addView(scroll)
        return wrapper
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

    private fun showAddCaptionDialog() {
        var captionColor = selectedColor
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val input = EditText(this).apply {
            hint = "Type your meme caption"
        }
        val scaleLabel = TextView(this).apply {
            text = "Text Size: 100%"
            setPadding(0, dp(12), 0, dp(4))
        }
        val scaleBar = SeekBar(this).apply {
            max = 150
            progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    scaleLabel.text = "Text Size: ${p + 50}%"
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        container.addView(input)
        container.addView(buildDialogColorPicker(captionColor) { picked -> captionColor = picked })
        container.addView(scaleLabel)
        container.addView(scaleBar)

        AlertDialog.Builder(this)
            .setTitle("Add Caption")
            .setView(container)
            .setPositiveButton("Add") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty()) {
                    val scale = (scaleBar.progress + 50) / 100f
                    editor.addCaption(value, captionColor, scale)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCaptionEditDialog(
        index: Int,
        currentText: String,
        currentColor: Int,
        currentScale: Float
    ) {
        var captionColor = currentColor
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val input = EditText(this).apply {
            setText(currentText)
            setSelection(text.length)
        }
        val initialProgress = ((currentScale * 100f).toInt() - 50).coerceIn(0, 150)
        val scaleLabel = TextView(this).apply {
            text = "Text Size: ${initialProgress + 50}%"
            setPadding(0, dp(12), 0, dp(4))
        }
        val scaleBar = SeekBar(this).apply {
            max = 150
            progress = initialProgress
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    scaleLabel.text = "Text Size: ${p + 50}%"
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        container.addView(input)
        container.addView(buildDialogColorPicker(captionColor) { picked -> captionColor = picked })
        container.addView(scaleLabel)
        container.addView(scaleBar)

        AlertDialog.Builder(this)
            .setTitle("Edit Caption")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val updated = input.text.toString().trim()
                if (updated.isNotEmpty()) {
                    val scale = (scaleBar.progress + 50) / 100f
                    editor.updateCaptionAt(index, updated.uppercase(), captionColor, scale)
                }
            }
            .setNeutralButton("Delete") { _, _ ->
                editor.removeElementAt(index)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun exportImage() {
        val bitmap = editor.exportBitmap()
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

enum class EditorTool { BRUSH, MARKER, ERASER }

private sealed interface CanvasElement {
    fun cloneItem(): CanvasElement
}

private data class ImageLayer(
    val bitmap: Bitmap,
    val index: Int
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy()
}

private data class StrokeElement(
    val path: Path,
    val color: Int,
    val width: Float,
    val alpha: Int,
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

    private val elements = mutableListOf<CanvasElement>()
    private val undoStack = mutableListOf<List<CanvasElement>>()
    private val redoStack = mutableListOf<List<CanvasElement>>()

    private var tool = EditorTool.BRUSH
    private var color = Color.RED
    private var brushSize = 12f
    private var activeStroke: StrokeElement? = null
    private var draggedCaptionIndex: Int? = null
    private var downX = 0f
    private var downY = 0f
    private var movedBeyondTap = false
    private var imageCount = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    fun setTool(value: EditorTool) {
        tool = value
    }

    fun setColor(value: Int) {
        color = value
    }

    fun setBrushSize(value: Float) {
        brushSize = value.coerceIn(2f, 90f)
    }

    private fun snapshot(): List<CanvasElement> = elements.map { it.cloneItem() }

    private fun saveState() {
        undoStack.add(snapshot())
        if (undoStack.size > 30) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(snapshot())
            elements.clear()
            elements.addAll(undoStack.removeAt(undoStack.lastIndex))
            invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(snapshot())
            elements.clear()
            elements.addAll(redoStack.removeAt(redoStack.lastIndex))
            invalidate()
        }
    }

    fun addImage(bitmap: Bitmap) {
        saveState()
        val maxSide = 1400
        val scale = min(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt(),
                (bitmap.height * scale).toInt(),
                true
            )
        } else {
            bitmap
        }
        val layerIdx = imageCount++
        elements.add(ImageLayer(scaled, layerIdx))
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
            invalidate()
        }
    }

    fun clearArtwork() {
        saveState()
        elements.clear()
        imageCount = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)

        elements.forEach { item ->
            when (item) {
                is ImageLayer -> drawImageLayer(canvas, item)
                is StrokeElement -> drawStroke(canvas, item)
                is CaptionItem -> drawCaption(canvas, item)
            }
        }
        activeStroke?.let { drawStroke(canvas, it) }
    }

    private fun drawImageLayer(canvas: Canvas, layer: ImageLayer) {
        if (width <= 0 || height <= 0) return
        val image = layer.bitmap
        val scale = min(width.toFloat() / image.width, height.toFloat() / image.height)
        val w = image.width * scale
        val h = image.height * scale
        val offset = (layer.index % 4) * 28f
        val dst = RectF(
            (width - w) / 2f + offset,
            (height - h) / 2f + offset,
            (width + w) / 2f + offset,
            (height + h) / 2f + offset
        )
        canvas.drawBitmap(image, null, dst, paint)
    }

    private fun drawStroke(canvas: Canvas, stroke: StrokeElement) {
        paint.color = stroke.color
        paint.strokeWidth = stroke.width
        paint.alpha = stroke.alpha
        paint.style = Paint.Style.STROKE
        paint.xfermode = if (stroke.mode == EditorTool.ERASER) {
            PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        } else {
            null
        }
        canvas.drawPath(stroke.path, paint)
        paint.xfermode = null
        paint.alpha = 255
    }

    private fun captionTextSizePx(caption: CaptionItem): Float =
        ((min(width, height) * 0.068f).coerceIn(34f, 84f)) * caption.scale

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

    private fun hitTestCaptionIndex(x: Float, y: Float): Int? {
        for (i in elements.indices.reversed()) {
            val item = elements[i]
            if (item is CaptionItem) {
                val textSizePx = captionTextSizePx(item)
                val hitRadius = textSizePx * 1.35f
                val cx = width * item.xRatio
                val cy = height * item.yRatio - textSizePx * 0.3f
                if (hypot(x - cx, y - cy) <= hitRadius) {
                    return i
                }
            }
        }
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                movedBeyondTap = false

                val touchedIndex = hitTestCaptionIndex(x, y)
                if (touchedIndex != null) {
                    saveState()
                    draggedCaptionIndex = touchedIndex
                    return true
                }

                saveState()
                val p = Path().apply { moveTo(x, y) }
                val alpha = if (tool == EditorTool.MARKER) 85 else 255
                val strokeWidth = if (tool == EditorTool.MARKER) brushSize * 2.2f else brushSize
                activeStroke = StrokeElement(p, color, strokeWidth, alpha, tool)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (hypot(x - downX, y - downY) > 16f) {
                    movedBeyondTap = true
                }

                val idx = draggedCaptionIndex
                val caption = idx?.let { elements.getOrNull(it) as? CaptionItem }
                if (caption != null && width > 0 && height > 0) {
                    caption.xRatio = (x / width).coerceIn(0.1f, 0.9f)
                    caption.yRatio = (y / height).coerceIn(0.08f, 0.92f)
                    invalidate()
                    return true
                }

                activeStroke?.let {
                    it.path.lineTo(x, y)
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val idx = draggedCaptionIndex
                if (idx != null) {
                    draggedCaptionIndex = null
                    val caption = elements.getOrNull(idx) as? CaptionItem
                    if (!movedBeyondTap && event.actionMasked == MotionEvent.ACTION_UP && caption != null) {
                        if (undoStack.isNotEmpty()) undoStack.removeAt(undoStack.lastIndex)
                        onCaptionTap?.invoke(idx, caption.text, caption.color, caption.scale)
                    }
                    invalidate()
                    return true
                }

                activeStroke?.let { elements.add(it) }
                activeStroke = null
                invalidate()
                return true
            }
        }
        return true
    }

    fun exportBitmap(): Bitmap {
        val out = Bitmap.createBitmap(maxOf(width, 1), maxOf(height, 1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        draw(canvas)
        return out
    }
}
