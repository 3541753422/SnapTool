package com.example.snaptool.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.snaptool.R
import com.example.snaptool.data.AppSettings
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

class UpdatePrompter(
    private val activity: AppCompatActivity,
    private val installPermissionLauncher: ActivityResultLauncher<Intent>
) {

    private var downloadJob: Job? = null
    private var pendingInstallFile: File? = null
    private var checking = false
    private var promptedTag: String? = null
    private var lastAutoCheckAt = 0L

    fun check(auto: Boolean, onFinished: (() -> Unit)? = null) {
        if (checking) {
            onFinished?.invoke()
            return
        }
        val sources = AppSettings(activity).updateRepos.mapNotNull { UpdateSource.parse(it) }
        if (sources.isEmpty()) {
            if (!auto) toast(R.string.update_no_repo)
            onFinished?.invoke()
            return
        }
        if (auto) {
            val now = System.currentTimeMillis()
            if (now - lastAutoCheckAt < AUTO_CHECK_INTERVAL_MS) return
            lastAutoCheckAt = now
        }
        checking = true
        if (!auto) toast(R.string.update_checking)
        activity.lifecycleScope.launch {
            val result = UpdateChecker.check(sources)
            checking = false
            onFinished?.invoke()
            val newest = UpdateChecker.selectNewest(result.releases, currentVersion())
            when {
                result.reachableSources == 0 -> if (!auto) toast(R.string.update_check_failed)
                newest == null -> if (!auto) toast(R.string.update_up_to_date)
                auto && newest.tag == promptedTag -> Unit
                else -> {
                    promptedTag = newest.tag
                    showUpdateDialog(newest)
                }
            }
        }
    }

    fun onInstallPermissionResult() {
        pendingInstallFile?.let { installApk(it) }
    }

    private fun currentVersion(): String =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName.orEmpty()

    private fun showUpdateDialog(release: ReleaseInfo) {
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.update_found_title, release.tag))
            .setMessage(release.notes.ifBlank { activity.getString(R.string.update_no_notes) })
            .setNegativeButton(android.R.string.cancel, null)
        if (release.apkUrl != null) {
            builder.setPositiveButton(R.string.action_download) { _, _ -> startDownload(release) }
            builder.setNeutralButton(R.string.action_open_release) { _, _ -> openUrl(release.pageUrl) }
        } else {
            builder.setPositiveButton(R.string.action_open_release) { _, _ -> openUrl(release.pageUrl) }
        }
        builder.show()
    }

    private fun startDownload(release: ReleaseInfo) {
        val url = release.apkUrl ?: return
        val fileName = "SnapTool-${release.tag.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
        val target = File(File(activity.cacheDir, UPDATE_DIR), fileName)
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        val container = FrameLayout(activity).apply {
            setPadding(dp(24), dp(16), dp(24), 0)
            addView(
                progressBar,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.update_downloading)
            .setView(container)
            .setNegativeButton(android.R.string.cancel) { _, _ -> downloadJob?.cancel() }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener { progressBar.isIndeterminate = false }
        dialog.show()
        downloadJob = activity.lifecycleScope.launch {
            val result = runCatching {
                UpdateChecker.download(url, target) { percent -> progressBar.progress = percent }
            }
            dialog.dismiss()
            result.onSuccess { installApk(it) }
            result.onFailure { error ->
                if (error !is CancellationException) toast(R.string.update_download_failed)
            }
        }
    }

    private fun installApk(file: File) {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            pendingInstallFile = file
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.install_permission_title)
                .setMessage(R.string.install_permission_message)
                .setPositiveButton(R.string.action_grant) { _, _ ->
                    installPermissionLauncher.launch(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}")
                        )
                    )
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> pendingInstallFile = null }
                .show()
            return
        }
        pendingInstallFile = null
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.update_install_failed)
        }
    }

    private fun openUrl(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            toast(R.string.no_browser)
        }
    }

    private fun toast(resId: Int) {
        Toast.makeText(activity, resId, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        activity.resources.displayMetrics
    ).toInt()

    private companion object {
        const val UPDATE_DIR = "updates"
        const val AUTO_CHECK_INTERVAL_MS = 60_000L
    }
}
