package com.memelab.editor

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private lateinit var editor: MemeCanvasView
    private val palette = intArrayOf(
        Color.WHITE, Color.BLACK, Color.RED, Color.YELLOW, Color.GREEN,
        Color.CYAN, Color.BLUE, Color.MAGENTA, Color.rgb(255, 128, 0),
        Color.rgb(150, 90, 255)
    )
    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            try {
                contentResolver.openInputStream(it)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap != null) editor.addImage(bitmap)
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Couldn't open that image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(17, 18, 25)
        window.navigationBarColor = Color.rgb(17, 18, 25)
        window.decorView.systemUiVisibility = 0

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(17, 18, 25))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 12, 16, 12)
        }
        val title = TextView(this).apply {
            text = "MemeLab"
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(actionButton("Undo") { editor.undo() })
        header.addView(actionButton("Redo") { editor.redo() })
        page.addView(header)

        editor = MemeCanvasView(this)
        val stage = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(36, 38, 49))
            setPadding(10, 10, 10, 10)
            addView(editor, FrameLayout.LayoutParams(-1, -1))
        }
        page.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 8, 8, 4)
        }
        tools.addView(actionButton("＋ Image") { imagePicker.launch("image/*") })
        tools.addView(actionButton("Text") { addCaption() })
        tools.addView(actionButton("Brush") { editor.setTool(EditorTool.BRUSH) })
        tools.addView(actionButton("Marker") { editor.setTool(EditorTool.MARKER) })
        tools.addView(actionButton("Eraser") { editor.setTool(EditorTool.ERASER) })
        page.addView(tools)

        val tools2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 2, 8, 8)
        }
        tools2.addView(actionButton("Line") { editor.setTool(EditorTool.LINE) })
        tools2.addView(actionButton("Rect") { editor.setTool(EditorTool.RECT) })
        tools2.addView(actionButton("Circle") { editor.setTool(EditorTool.CIRCLE) })
        tools2.addView(actionButton("Clear") { editor.clearArtwork() })
        tools2.addView(actionButton("Export") { exportImage() })
        page.addView(tools2)

        val colors = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(8, 2, 8, 10)
        }
        palette.forEach { color ->
            val swatch = View(this).apply {
                setBackgroundColor(color)
                setOnClickListener { editor.setColor(color) }
            }
            val lp = LinearLayout.LayoutParams(0, 32, 1f).apply {
                setMargins(3, 0, 3, 0)
            }
            colors.addView(swatch, lp)
        }
        page.addView(colors)

        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 0, 12, 8)
        }
        sizeRow.addView(TextView(this).apply {
            text = "Brush size"
            setTextColor(Color.LTGRAY)
        })
        val size = SeekBar(this).apply {
            max = 70
            progress = 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                    editor.setBrushSize((p + 2).toFloat())
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        sizeRow.addView(size, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(sizeRow)

        setContentView(page)
    }

    private fun actionButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(48, 50, 65)))
            setPadding(7, 2, 7, 2)
            setOnClickListener { action() }
        }

    private fun addCaption() {
        val input = EditText(this).apply { hint = "Type your meme caption" }
        AlertDialog.Builder(this)
            .setTitle("Add text")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty()) editor.addCaption(value)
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
}

enum class EditorTool { BRUSH, MARKER, ERASER, LINE, RECT, CIRCLE }

private data class Stroke(
    val path: Path,
    val color: Int,
    val width: Float,
    val alpha: Int,
    val mode: EditorTool,
    val startX: Float = 0f,
    val startY: Float = 0f,
    var endX: Float = 0f,
    var endY: Float = 0f
)

class MemeCanvasView(context: android.content.Context) : View(context) {
    private val artwork = mutableListOf<Any>()
    private val undoStack = mutableListOf<List<Any>>()
    private val redoStack = mutableListOf<List<Any>>()
    private var tool = EditorTool.BRUSH
    private var color = Color.RED
    private var brushSize = 12f
    private var activeStroke: Stroke? = null
    private var baseBitmap: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    init { setLayerType(View.LAYER_TYPE_SOFTWARE, null) }

    fun setTool(value: EditorTool) { tool = value }
    fun setColor(value: Int) { color = value }
    fun setBrushSize(value: Float) { brushSize = value.coerceIn(2f, 90f) }

    private fun saveState() {
        undoStack.add(artwork.toList())
        if (undoStack.size > 30) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            redoStack.add(artwork.toList())
            artwork.clear(); artwork.addAll(undoStack.removeAt(undoStack.lastIndex))
            invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(artwork.toList())
            artwork.clear(); artwork.addAll(redoStack.removeAt(redoStack.lastIndex))
            invalidate()
        }
    }

    fun addImage(bitmap: Bitmap) {
        saveState()
        val maxSide = 1400
        val scale = min(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        baseBitmap = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        invalidate()
    }

    fun addCaption(text: String) {
        saveState()
        artwork.add(Caption(text.uppercase(), color))
        invalidate()
    }

    fun clearArtwork() {
        saveState()
        artwork.clear()
        baseBitmap = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)
        val image = baseBitmap
        if (image != null) {
            val scale = min(width.toFloat() / image.width, height.toFloat() / image.height)
            val w = image.width * scale
            val h = image.height * scale
            val dst = RectF((width-w)/2, (height-h)/2, (width+w)/2, (height+h)/2)
            canvas.drawBitmap(image, null, dst, paint)
        }
        artwork.forEach { item ->
            when (item) {
                is Stroke -> drawStroke(canvas, item)
                is Caption -> drawCaption(canvas, item)
            }
        }
        activeStroke?.let { drawStroke(canvas, it) }
    }

    private fun drawStroke(canvas: Canvas, stroke: Stroke) {
        paint.color = stroke.color
        paint.strokeWidth = stroke.width
        paint.alpha = stroke.alpha
        paint.style = Paint.Style.STROKE
        paint.xfermode = if (stroke.mode == EditorTool.ERASER) android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) else null
        when (stroke.mode) {
            EditorTool.LINE -> canvas.drawLine(stroke.startX, stroke.startY, stroke.endX, stroke.endY, paint)
            EditorTool.RECT -> canvas.drawRect(stroke.startX, stroke.startY, stroke.endX, stroke.endY, paint)
            EditorTool.CIRCLE -> {
                val r = RectF(stroke.startX, stroke.startY, stroke.endX, stroke.endY)
                canvas.drawOval(r, paint)
            }
            else -> canvas.drawPath(stroke.path, paint)
        }
        paint.xfermode = null
        paint.alpha = 255
    }

    private fun drawCaption(canvas: Canvas, caption: Caption) {
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 52f
        paint.strokeWidth = 7f
        paint.color = Color.BLACK
        paint.style = Paint.Style.STROKE
        canvas.drawText(caption.text, width / 2f, height * 0.13f, paint)
        paint.style = Paint.Style.FILL
        paint.color = caption.color
        canvas.drawText(caption.text, width / 2f, height * 0.13f, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                saveState()
                val p = Path().apply { moveTo(x, y) }
                val alpha = if (tool == EditorTool.MARKER) 85 else 255
                activeStroke = Stroke(p, color, if (tool == EditorTool.MARKER) brushSize * 2.2f else brushSize,
                    alpha, tool, x, y, x, y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                activeStroke?.let {
                    if (it.mode == EditorTool.BRUSH || it.mode == EditorTool.MARKER || it.mode == EditorTool.ERASER) {
                        it.path.lineTo(x, y)
                    }
                    it.endX = x; it.endY = y
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeStroke?.let { artwork.add(it) }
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

    private data class Caption(val text: String, val color: Int)
}
