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
import kotlin.math.hypot
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private lateinit var editor: MemeCanvasView
    private lateinit var brushSizeLabel: TextView
    private lateinit var pickerBtn: Button
    private lateinit var captionSheet: LinearLayout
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
                        val addedIndex = editor.addImage(bitmap)
                        showImageDrawerDialog(addedIndex)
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

        // Canvas Stage + Floating Modern Caption Sheet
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
            onImageTap = { index ->
                showImageDrawerDialog(index)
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

        captionSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(12).toFloat()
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

        // Color Swatches + Custom Color Picker Row
        val colorScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(14), dp(2), dp(14), dp(8))
            clipToPadding = false
        }
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        pickerBtn = Button(this).apply {
            text = "Picker"
            textSize = 11f
            isAllCaps = false
            maxLines = 1
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(selectedColor)
            setPadding(dp(10), 0, dp(10), 0)
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                marginEnd = dp(10)
            }
        }
        pickerBtn.setOnClickListener {
            showCustomColorDialog(selectedColor) { picked ->
                applySelectedColor(picked)
            }
        }
        colorRow.addView(pickerBtn)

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

        toolRow.addView(toolActionButton("Image", R.drawable.ic_add_photo_plus) {
            imagePicker.launch("image/*")
        })
        toolRow.addView(toolActionButton("Text", R.drawable.ic_text) {
            openCaptionSheet(
                editingIndex = null,
                initialText = "",
                initialColor = selectedColor,
                initialScale = 1.0f
            )
        })

        val modeButtons = listOf(
            Triple(EditorTool.BRUSH, "Brush", R.drawable.ic_brush),
            Triple(EditorTool.EYEDROPPER, "Eyedropper", null),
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

        applySelectedColor(selectedColor)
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

        // Live preview card inside the sheet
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

        // Styled dark text field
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

        // Color strip inside sheet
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
        val customBtn = Button(this).apply {
            text = "Custom"
            textSize = 11f
            isAllCaps = false
            maxLines = 1
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)).apply {
                marginEnd = dp(8)
            }
            setOnClickListener {
                showCustomColorDialog(activeColor) { picked ->
                    activeColor = picked
                    previewText.setTextColor(activeColor)
                    refreshSheetDots()
                }
            }
        }
        colorRow.addView(customBtn)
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

        // Size slider row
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

        // Action row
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
        if (::pickerBtn.isInitialized) {
            pickerBtn.backgroundTintList = ColorStateList.valueOf(newColor)
            val luminance = Color.luminance(newColor)
            pickerBtn.setTextColor(if (luminance > 0.5) Color.BLACK else Color.WHITE)
        }
        refreshSwatchSelection()
    }

    private fun showImageDrawerDialog(index: Int) {
        val info = editor.getImageInfo(index) ?: return
        var workingScale = info.userScale

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
        }

        val resizeLabel = TextView(this).apply {
            text = "Resize: ${(workingScale * 100f).toInt()}%"
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(4))
        }
        val initialProgress = ((workingScale * 100f).toInt() - 25).coerceIn(0, 275)
        val resizeBar = SeekBar(this).apply {
            max = 275
            progress = initialProgress
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    workingScale = (p + 25) / 100f
                    resizeLabel.text = "Resize: ${(workingScale * 100f).toInt()}%"
                    editor.setImageScaleAt(index, workingScale)
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        container.addView(resizeLabel)
        container.addView(resizeBar)

        container.addView(TextView(this).apply {
            text = "Crop Aspect"
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(6))
        })

        val cropRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cropOptions = listOf(
            "1:1" to (1f / 1f),
            "4:3" to (4f / 3f),
            "16:9" to (16f / 9f),
            "Full" to null
        )
        cropOptions.forEach { (label, ratio) ->
            cropRow.addView(Button(this).apply {
                text = label
                textSize = 11f
                isAllCaps = false
                maxLines = 1
                minimumWidth = 0
                minWidth = 0
                minimumHeight = 0
                minHeight = 0
                setPadding(dp(10), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    editor.cropImageAspectAt(index, ratio)
                    Toast.makeText(this@MainActivity, "Applied $label crop", Toast.LENGTH_SHORT).show()
                }
            })
        }
        container.addView(cropRow)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, 0)
        }

        val drawBtn = Button(this).apply {
            text = "Draw on Image"
            textSize = 12f
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#7C3AED"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginEnd = dp(8)
            }
        }

        val cutBtn = Button(this).apply {
            text = "Cut Image"
            textSize = 12f
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#B91C1C"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38))
        }

        actionRow.addView(drawBtn)
        actionRow.addView(cutBtn)
        container.addView(actionRow)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Image Tools")
            .setView(container)
            .setPositiveButton("Done", null)
            .create()

        drawBtn.setOnClickListener {
            selectTool(EditorTool.BRUSH)
            editor.selectImageForDrawing(index)
            Toast.makeText(this, "Drawing locked to this image (use Brush or Eraser)", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        cutBtn.setOnClickListener {
            editor.removeElementAt(index)
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showCustomColorDialog(initialColor: Int, onColorConfirmed: (Int) -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        var hue = if (hsv[1] == 0f) 0f else hsv[0]
        var sat = hsv[1]
        var valBright = hsv[2]

        fun currentRgb(): Int = Color.HSVToColor(floatArrayOf(hue, sat, valBright))

        val preview = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply {
                bottomMargin = dp(12)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(currentRgb())
            }
        }

        fun syncPreview() {
            (preview.background as? GradientDrawable)?.setColor(currentRgb())
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        container.addView(preview)

        container.addView(TextView(this).apply { text = "Hue" })
        container.addView(SeekBar(this).apply {
            max = 360
            progress = hue.toInt().coerceIn(0, 360)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    hue = p.toFloat()
                    syncPreview()
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        container.addView(TextView(this).apply {
            text = "Saturation"
            setPadding(0, dp(8), 0, 0)
        })
        container.addView(SeekBar(this).apply {
            max = 100
            progress = (sat * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    sat = p / 100f
                    syncPreview()
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        container.addView(TextView(this).apply {
            text = "Brightness"
            setPadding(0, dp(8), 0, 0)
        })
        container.addView(SeekBar(this).apply {
            max = 100
            progress = (valBright * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    valBright = p / 100f
                    syncPreview()
                }

                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        AlertDialog.Builder(this)
            .setTitle("Pick Color")
            .setView(container)
            .setPositiveButton("Use Color") { _, _ ->
                onColorConfirmed(currentRgb())
            }
            .setNegativeButton("Cancel", null)
            .show()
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

enum class EditorTool { BRUSH, EYEDROPPER, ERASER }

private sealed interface CanvasElement {
    fun cloneItem(): CanvasElement
}

private data class ImageLayer(
    var bitmap: Bitmap,
    val originalBitmap: Bitmap,
    var xRatio: Float,
    var yRatio: Float,
    var userScale: Float = 1.0f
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
    var onImageTap: ((Int) -> Unit)? = null
    var onColorSampled: ((Int, Boolean) -> Unit)? = null

    private val elements = mutableListOf<CanvasElement>()
    private val undoStack = mutableListOf<List<CanvasElement>>()
    private val redoStack = mutableListOf<List<CanvasElement>>()

    private var tool = EditorTool.BRUSH
    private var color = Color.RED
    private var brushSize = 12f
    private var activeStroke: StrokeElement? = null
    private var draggedCaptionIndex: Int? = null
    private var draggedImageIndex: Int? = null
    private var drawingTargetImageIndex: Int? = null
    private var pinchInitialDist = 0f
    private var pinchInitialScale = 1.0f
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
    }

    init {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    fun setTool(value: EditorTool) {
        tool = value
        if (value != EditorTool.EYEDROPPER) {
            isSamplingColor = false
            invalidate()
        }
    }

    fun setColor(value: Int) {
        color = value
    }

    fun setBrushSize(value: Float) {
        brushSize = value.coerceIn(2f, 90f)
    }

    fun selectImageForDrawing(index: Int) {
        drawingTargetImageIndex = if (elements.getOrNull(index) is ImageLayer) index else null
    }

    fun getImageInfo(index: Int): ImageLayer? = elements.getOrNull(index) as? ImageLayer

    fun setImageScaleAt(index: Int, newScale: Float) {
        val layer = elements.getOrNull(index) as? ImageLayer ?: return
        layer.userScale = newScale.coerceIn(0.25f, 3.0f)
        invalidate()
    }

    fun cropImageAspectAt(index: Int, aspectRatio: Float?) {
        val layer = elements.getOrNull(index) as? ImageLayer ?: return
        saveState()
        val source = layer.originalBitmap
        if (aspectRatio == null) {
            layer.bitmap = source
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
        )
        invalidate()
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
            drawingTargetImageIndex = null
            invalidate()
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            undoStack.add(snapshot())
            elements.clear()
            elements.addAll(redoStack.removeAt(redoStack.lastIndex))
            drawingTargetImageIndex = null
            invalidate()
        }
    }

    fun addImage(bitmap: Bitmap): Int {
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
        val existingImages = elements.count { it is ImageLayer }
        val shift = ((existingImages % 4) - 1.5f) * 0.06f
        elements.add(
            ImageLayer(
                bitmap = scaled,
                originalBitmap = scaled,
                xRatio = (0.5f + shift).coerceIn(0.2f, 0.8f),
                yRatio = (0.5f + shift).coerceIn(0.2f, 0.8f),
                userScale = 1.0f
            )
        )
        val index = elements.lastIndex
        drawingTargetImageIndex = index
        invalidate()
        return index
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
            if (drawingTargetImageIndex == index) {
                drawingTargetImageIndex = null
            }
            invalidate()
        }
    }

    fun clearArtwork() {
        saveState()
        elements.clear()
        drawingTargetImageIndex = null
        invalidate()
    }

    private fun renderArtwork(canvas: Canvas) {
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

    private fun sampleColorAt(x: Float, y: Float): Int {
        if (width <= 0 || height <= 0) return color
        val clampedX = x.toInt().coerceIn(0, width - 1)
        val clampedY = y.toInt().coerceIn(0, height - 1)
        val temp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val tempCanvas = Canvas(temp)
        renderArtwork(tempCanvas)
        val pixel = temp.getPixel(clampedX, clampedY)
        temp.recycle()
        return Color.rgb(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderArtwork(canvas)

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

    private fun imageRect(layer: ImageLayer): RectF {
        val image = layer.bitmap
        val baseScale = min(width.toFloat() / image.width, height.toFloat() / image.height)
        val w = image.width * baseScale * layer.userScale
        val h = image.height * baseScale * layer.userScale
        val cx = width * layer.xRatio
        val cy = height * layer.yRatio
        return RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
    }

    private fun drawImageLayer(canvas: Canvas, layer: ImageLayer) {
        if (width <= 0 || height <= 0) return
        canvas.drawBitmap(layer.bitmap, null, imageRect(layer), paint)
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
            if (item is ImageLayer && imageRect(item).contains(x, y)) {
                return i
            }
        }
        return null
    }

    private fun pointerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0))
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
                    return true
                }

                val targetIdx = drawingTargetImageIndex
                val targetLayer = targetIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (targetLayer != null && imageRect(targetLayer).contains(x, y)) {
                    saveState()
                    draggedImageIndex = targetIdx
                    return true
                }

                val touchedImage = hitTestImageIndex(x, y)
                if (touchedImage != null) {
                    saveState()
                    draggedImageIndex = touchedImage
                    return true
                }

                saveState()
                val p = Path().apply { moveTo(x, y) }
                activeStroke = StrokeElement(p, color, brushSize, 255, tool)
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val imgIdx = draggedImageIndex
                val imgLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && event.pointerCount >= 2) {
                    pinchInitialDist = pointerDistance(event).coerceAtLeast(1f)
                    pinchInitialScale = imgLayer.userScale
                    return true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (hypot(x - downX, y - downY) > 16f) {
                    movedBeyondTap = true
                }

                val capIdx = draggedCaptionIndex
                val caption = capIdx?.let { elements.getOrNull(it) as? CaptionItem }
                if (caption != null && width > 0 && height > 0) {
                    caption.xRatio = (x / width).coerceIn(0.1f, 0.9f)
                    caption.yRatio = (y / height).coerceIn(0.08f, 0.92f)
                    invalidate()
                    return true
                }

                val imgIdx = draggedImageIndex
                val imgLayer = imgIdx?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null && width > 0 && height > 0) {
                    if (event.pointerCount >= 2) {
                        val dist = pointerDistance(event)
                        if (pinchInitialDist <= 0f) {
                            pinchInitialDist = dist.coerceAtLeast(1f)
                            pinchInitialScale = imgLayer.userScale
                        } else if (dist > 1f) {
                            imgLayer.userScale = (pinchInitialScale * (dist / pinchInitialDist)).coerceIn(0.25f, 3.0f)
                        }
                        val midX = (event.getX(0) + event.getX(1)) * 0.5f
                        val midY = (event.getY(0) + event.getY(1)) * 0.5f
                        imgLayer.xRatio = (midX / width).coerceIn(0.05f, 0.95f)
                        imgLayer.yRatio = (midY / height).coerceIn(0.05f, 0.95f)
                    } else {
                        imgLayer.xRatio = (x / width).coerceIn(0.05f, 0.95f)
                        imgLayer.yRatio = (y / height).coerceIn(0.05f, 0.95f)
                    }
                    invalidate()
                    return true
                }

                activeStroke?.let {
                    it.path.lineTo(x, y)
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                pinchInitialDist = 0f
                val imgLayer = draggedImageIndex?.let { elements.getOrNull(it) as? ImageLayer }
                if (imgLayer != null) {
                    pinchInitialScale = imgLayer.userScale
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

                val imgIdx = draggedImageIndex
                if (imgIdx != null) {
                    draggedImageIndex = null
                    pinchInitialDist = 0f
                    if (!movedBeyondTap && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (undoStack.isNotEmpty()) undoStack.removeAt(undoStack.lastIndex)
                        onImageTap?.invoke(imgIdx)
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
