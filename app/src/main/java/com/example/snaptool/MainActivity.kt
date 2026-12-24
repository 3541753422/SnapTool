package com.example.snaptool

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.example.snaptool.capture.CaptureService
import com.example.snaptool.data.AppSettings
import com.example.snaptool.data.ImageStore
import com.example.snaptool.data.ScreenshotAdapter
import com.example.snaptool.data.Watermark
import com.example.snaptool.data.WatermarkPreset
import com.example.snaptool.data.WatermarkPreview
import com.example.snaptool.data.WatermarkStyle
import com.example.snaptool.databinding.ActivityMainBinding
import com.example.snaptool.databinding.ItemPresetBinding
import com.example.snaptool.ui.applyGlassBackground
import com.example.snaptool.ui.applySystemBarInsets
import com.example.snaptool.update.UpdatePrompter
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var settings: AppSettings
    private lateinit var adapter: ScreenshotAdapter

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                CaptureService.start(this, result.resultCode, data)
            } else {
                toast(R.string.capture_permission_denied)
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { requestCapture() }

    private val updateInstallPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            updatePrompter.onInstallPermissionResult()
        }

    private lateinit var updatePrompter: UpdatePrompter

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        applyGlassBackground(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)
        settings = AppSettings(this)
        updatePrompter = UpdatePrompter(this, updateInstallPermissionLauncher)

        binding.btnToggle.setOnClickListener {
            if (CaptureService.isRunning.value) CaptureService.stop(this) else startCaptureService()
        }
        binding.btnOverlayPermission.setOnClickListener { requestOverlayPermission() }
        binding.toolbar.inflateMenu(R.menu.menu_main)
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_about) {
                startActivity(Intent(this, AboutActivity::class.java))
                true
            } else {
                false
            }
        }

        setupSettings()
        setupHistory()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                CaptureService.isRunning.collect { updateServiceState(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateServiceState(CaptureService.isRunning.value)
        loadHistory()
        updatePrompter.check(auto = true)
    }

    private fun startCaptureService() {
        if (!Settings.canDrawOverlays(this)) {
            toast(R.string.need_overlay_permission)
            requestOverlayPermission()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        requestCapture()
    }

    private fun requestCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun requestOverlayPermission() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        )
    }

    private fun updateServiceState(running: Boolean) {
        val overlayGranted = Settings.canDrawOverlays(this)
        binding.statusText.text = getString(if (running) R.string.status_running else R.string.status_stopped)
        binding.btnToggle.text = getString(if (running) R.string.action_stop_ball else R.string.action_start_ball)
        binding.permissionText.text = getString(
            if (overlayGranted) R.string.overlay_granted else R.string.overlay_missing
        )
        binding.btnOverlayPermission.isVisible = !overlayGranted
    }

    private fun setupSettings() {
        binding.delayGroup.check(
            when (settings.captureDelaySeconds) {
                1 -> R.id.btnDelay1
                3 -> R.id.btnDelay3
                5 -> R.id.btnDelay5
                else -> R.id.btnDelay0
            }
        )
        binding.delayGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                settings.captureDelaySeconds = when (checkedId) {
                    R.id.btnDelay1 -> 1
                    R.id.btnDelay3 -> 3
                    R.id.btnDelay5 -> 5
                    else -> 0
                }
            }
        }

        binding.formatGroup.check(if (settings.useJpeg) R.id.btnFormatJpeg else R.id.btnFormatPng)
        binding.formatGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                settings.useJpeg = checkedId == R.id.btnFormatJpeg
                binding.qualityRow.isVisible = settings.useJpeg
            }
        }

        binding.qualitySlider.value = settings.jpegQuality.toFloat().coerceIn(50f, 100f)
        binding.qualitySlider.addOnChangeListener { _, value, _ ->
            settings.jpegQuality = value.toInt()
            binding.qualityLabel.text = getString(R.string.setting_quality, value.toInt())
        }
        binding.qualityLabel.text = getString(R.string.setting_quality, settings.jpegQuality)
        binding.qualityRow.isVisible = settings.useJpeg

        binding.switchEditor.isChecked = settings.openEditor
        binding.switchEditor.setOnCheckedChangeListener { _, isChecked ->
            settings.openEditor = isChecked
        }

        val styles = settings.watermarkStyles
        WatermarkStyle.entries.forEach { style ->
            binding.watermarkGroup.findViewById<Chip>(watermarkChipId(style)).isChecked = style in styles
        }
        binding.watermarkTextLayout.isVisible = WatermarkStyle.TEXT in styles
        binding.watermarkGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val selected = checkedIds.mapNotNull { watermarkStyleOrNull(it) }.toSet()
            settings.watermarkStyles = selected
            binding.watermarkTextLayout.isVisible = WatermarkStyle.TEXT in selected
            renderPresets()
        }
        binding.watermarkTextInput.setText(settings.watermarkText)
        binding.watermarkTextInput.doAfterTextChanged { text ->
            settings.watermarkText = text?.toString().orEmpty()
            renderPresets()
        }
        renderPresets()
    }

    private fun renderPresets() {
        val content = Watermark.content(this, settings.watermarkStyles, settings.watermarkText, System.currentTimeMillis())
            .let { if (it.isEmpty) Watermark.content(this, WatermarkStyle.entries.toSet(), SAMPLE_TEXT, System.currentTimeMillis()) else it }
        val selectedPreset = settings.watermarkPreset
        val outlineColor = MaterialColors.getColor(binding.presetRow, com.google.android.material.R.attr.colorOutline)
        val accentColor = MaterialColors.getColor(binding.presetRow, com.google.android.material.R.attr.colorPrimary)
        binding.presetRow.removeAllViews()
        WatermarkPreset.entries.forEach { preset ->
            val item = ItemPresetBinding.inflate(layoutInflater, binding.presetRow, false)
            item.presetName.text = getString(presetLabel(preset))
            item.presetImage.contentDescription = item.presetName.text
            item.presetImage.setImageBitmap(WatermarkPreview.render(content, preset))
            item.presetImage.clipToOutline = true
            val border = dp(3)
            item.presetImage.setPadding(border, border, border, border)
            item.presetImage.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setStroke(
                    dp(if (preset == selectedPreset) 2 else 1),
                    if (preset == selectedPreset) accentColor else outlineColor
                )
            }
            item.root.setOnClickListener {
                settings.watermarkPreset = preset
                renderPresets()
            }
            binding.presetRow.addView(item.root)
        }
    }

    private fun presetLabel(preset: WatermarkPreset): Int = when (preset) {
        WatermarkPreset.CAMERA -> R.string.preset_camera
        WatermarkPreset.MINIMAL -> R.string.preset_minimal
        WatermarkPreset.FILM -> R.string.preset_film
        WatermarkPreset.MAGAZINE -> R.string.preset_magazine
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    private fun watermarkChipId(style: WatermarkStyle): Int = when (style) {
        WatermarkStyle.TEXT -> R.id.chipWatermarkText
        WatermarkStyle.AUTHOR -> R.id.chipWatermarkAuthor
        WatermarkStyle.TIME -> R.id.chipWatermarkTime
        WatermarkStyle.APP_NAME -> R.id.chipWatermarkAppName
    }

    private fun watermarkStyleOrNull(chipId: Int): WatermarkStyle? =
        WatermarkStyle.entries.firstOrNull { watermarkChipId(it) == chipId }

    private fun setupHistory() {
        adapter = ScreenshotAdapter(
            onClick = { openScreenshot(it) },
            onLongClick = { confirmDelete(it) }
        )
        binding.historyList.layoutManager = GridLayoutManager(this, HISTORY_COLUMNS)
        binding.historyList.adapter = adapter
    }

    private fun loadHistory() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { ImageStore.query(this@MainActivity) }
            adapter.submit(list)
            binding.emptyText.isVisible = list.isEmpty()
        }
    }

    private fun openScreenshot(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "image/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.no_viewer)
        }
    }

    private fun confirmDelete(uri: Uri) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_title)
            .setMessage(R.string.delete_message)
            .setPositiveButton(R.string.action_delete) { _, _ -> deleteScreenshot(uri) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteScreenshot(uri: Uri) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { ImageStore.delete(this@MainActivity, uri) }
            loadHistory()
        }
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val HISTORY_COLUMNS = 3
        const val SAMPLE_TEXT = "示例文字"
    }
}
