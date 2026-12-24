package com.example.snaptool

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.snaptool.data.AppSettings
import com.example.snaptool.data.ImageStore
import com.example.snaptool.data.Watermark
import com.example.snaptool.databinding.ActivityEditBinding
import com.example.snaptool.editor.EditCanvasView
import com.example.snaptool.ui.applyGlassBackground
import com.example.snaptool.ui.applySystemBarInsets
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditBinding
    private var imagePath: String? = null
    private var saving = false

    private val paletteColors = intArrayOf(
        Color.RED,
        Color.parseColor("#FF9800"),
        Color.YELLOW,
        Color.GREEN,
        Color.BLUE,
        Color.WHITE,
        Color.BLACK
    )
    private val paletteDrawables = mutableListOf<GradientDrawable>()

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        applyGlassBackground(this)
        binding = ActivityEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)

        imagePath = intent.getStringExtra(EXTRA_IMAGE_PATH)
        val bitmap = imagePath?.let { BitmapFactory.decodeFile(it) }
        if (bitmap == null) {
            toast(R.string.error_load_image)
            finish()
            return
        }
        binding.canvas.setImage(bitmap)

        setupToolbar()
        setupPalette()
        setupToolOptions()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmClose()
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            imagePath?.let { File(it).delete() }
        }
    }

    private fun setupToolbar() {
        binding.btnClose.setOnClickListener { confirmClose() }
        binding.btnUndo.setOnClickListener { binding.canvas.undo() }
        binding.btnShare.setOnClickListener { save(share = true) }
        binding.btnSave.setOnClickListener { save(share = false) }
        binding.btnUndo.isEnabled = false
        binding.canvas.onChanged = {
            binding.btnUndo.isEnabled = binding.canvas.hasChanges()
        }
    }

    private fun setupPalette() {
        val outlineColor = MaterialColors.getColor(
            binding.paletteRow,
            com.google.android.material.R.attr.colorOutline
        )
        val selectedColor = MaterialColors.getColor(
            binding.paletteRow,
            com.google.android.material.R.attr.colorOnSurface
        )
        paletteColors.forEachIndexed { index, color ->
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                setStroke(dp(1), outlineColor)
            }
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(SWATCH_SIZE_DP), dp(SWATCH_SIZE_DP)).apply {
                    marginEnd = dp(SWATCH_MARGIN_DP)
                }
                background = drawable
                setOnClickListener { selectColor(index, outlineColor, selectedColor) }
            }
            paletteDrawables += drawable
            binding.paletteRow.addView(swatch)
        }
        selectColor(0, outlineColor, selectedColor)
    }

    private fun selectColor(index: Int, outlineColor: Int, selectedColor: Int) {
        binding.canvas.setColor(paletteColors[index])
        paletteDrawables.forEachIndexed { i, drawable ->
            if (i == index) {
                drawable.setStroke(dp(3), selectedColor)
            } else {
                drawable.setStroke(dp(1), outlineColor)
            }
        }
    }

    private fun setupToolOptions() {
        binding.toolGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val tool = when (checkedId) {
                R.id.btnCrop -> EditCanvasView.Tool.CROP
                R.id.btnText -> EditCanvasView.Tool.TEXT
                R.id.btnMosaic -> EditCanvasView.Tool.MOSAIC
                else -> EditCanvasView.Tool.BRUSH
            }
            selectTool(tool)
        }
        binding.toolGroup.check(R.id.btnBrush)

        binding.strokeLabel.text = getString(R.string.stroke_width, binding.strokeSlider.value.toInt())
        binding.strokeSlider.addOnChangeListener { _, value, _ ->
            binding.canvas.setStrokeWidth(value)
            binding.strokeLabel.text = getString(R.string.stroke_width, value.toInt())
        }

        binding.btnApplyCrop.setOnClickListener { binding.canvas.applyPendingCrop() }
        binding.canvas.onTextRequested = { showTextDialog() }
    }

    private fun selectTool(tool: EditCanvasView.Tool) {
        binding.canvas.setTool(tool)
        binding.paletteRow.isVisible = tool == EditCanvasView.Tool.BRUSH || tool == EditCanvasView.Tool.TEXT
        binding.strokeRow.isVisible = tool == EditCanvasView.Tool.BRUSH
        binding.btnApplyCrop.isVisible = tool == EditCanvasView.Tool.CROP
    }

    private fun showTextDialog() {
        val input = TextInputEditText(this).apply { hint = getString(R.string.hint_text) }
        val container = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(
                input,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_text_title)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                binding.canvas.addText(input.text?.toString().orEmpty())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener { input.requestFocus() }
        dialog.show()
    }

    private fun save(share: Boolean) {
        if (saving) return
        saving = true
        binding.canvas.applyPendingCrop()
        val bitmap = binding.canvas.render()
        val settings = AppSettings(this)
        val captureTime = imagePath?.let { File(it).lastModified() }?.takeIf { it > 0 }
            ?: System.currentTimeMillis()
        Watermark.apply(
            bitmap,
            Watermark.content(this, settings.watermarkStyles, settings.watermarkText, captureTime),
            settings.watermarkPreset
        )
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ImageStore.save(this@EditActivity, bitmap, settings.useJpeg, settings.jpegQuality)
                }
            }
            bitmap.recycle()
            saving = false
            result.onSuccess { uri ->
                toast(R.string.saved)
                if (share) {
                    shareScreenshot(uri, if (settings.useJpeg) "image/jpeg" else "image/png")
                }
                finish()
            }
            result.onFailure { toast(R.string.save_failed) }
        }
    }

    private fun shareScreenshot(uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_chooser)))
    }

    private fun confirmClose() {
        if (!binding.canvas.hasChanges()) {
            finish()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.discard_title)
            .setMessage(R.string.discard_message)
            .setPositiveButton(R.string.action_discard) { _, _ -> finish() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    companion object {
        const val EXTRA_IMAGE_PATH = "image_path"
        private const val SWATCH_SIZE_DP = 32
        private const val SWATCH_MARGIN_DP = 8
    }
}
