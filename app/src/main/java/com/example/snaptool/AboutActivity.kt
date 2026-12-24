package com.example.snaptool

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.example.snaptool.data.AppSettings
import com.example.snaptool.databinding.ActivityAboutBinding
import com.example.snaptool.databinding.ItemRepoBinding
import com.example.snaptool.ui.applySystemBarInsets
import com.example.snaptool.update.ReleaseInfo
import com.example.snaptool.update.UpdateChecker
import com.example.snaptool.update.UpdateSource
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding
    private lateinit var settings: AppSettings
    private var downloadJob: Job? = null
    private var pendingInstallFile: File? = null

    private val installPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            pendingInstallFile?.let { installApk(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)
        settings = AppSettings(this)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.versionText.text = getString(R.string.about_version, currentVersion())
        binding.developerText.text = getString(R.string.about_developer, getString(R.string.developer_name))
        binding.emailText.text = getString(R.string.about_email, getString(R.string.developer_email))
        binding.emailText.setOnClickListener { sendMail() }
        binding.currentVersionText.text = getString(R.string.update_current_version, currentVersion())
        binding.repoHintText.text = getString(R.string.update_repo_hint, UpdateSource.supportedPlatforms)
        binding.btnAddRepo.setOnClickListener { addRepo() }
        binding.btnCheckUpdate.setOnClickListener { checkUpdate() }
        renderRepos()
    }

    private fun currentVersion(): String =
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    private fun sendMail() {
        val intent = Intent(
            Intent.ACTION_SENDTO,
            Uri.parse("mailto:${getString(R.string.developer_email)}")
        ).apply {
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name))
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.no_mail_app)
        }
    }

    private fun renderRepos() {
        binding.repoList.removeAllViews()
        settings.updateRepos.forEach { repo ->
            val row = ItemRepoBinding.inflate(layoutInflater, binding.repoList, false)
            row.repoUrl.text = repo
            row.btnRemoveRepo.setOnClickListener { removeRepo(repo) }
            binding.repoList.addView(row.root)
        }
    }

    private fun addRepo() {
        val source = UpdateSource.parse(binding.repoInput.text?.toString().orEmpty())
        if (source == null) {
            binding.repoInputLayout.error =
                getString(R.string.repo_invalid, UpdateSource.supportedPlatforms)
            return
        }
        binding.repoInputLayout.error = null
        val repos = settings.updateRepos
        if (repos.any { it.equals(source.pageUrl, ignoreCase = true) }) {
            toast(R.string.repo_duplicated)
            return
        }
        settings.updateRepos = repos + source.pageUrl
        binding.repoInput.text?.clear()
        renderRepos()
    }

    private fun removeRepo(repo: String) {
        settings.updateRepos = settings.updateRepos - repo
        renderRepos()
    }

    private fun checkUpdate() {
        val sources = settings.updateRepos.mapNotNull { UpdateSource.parse(it) }
        if (sources.isEmpty()) {
            toast(R.string.update_no_repo)
            return
        }
        binding.btnCheckUpdate.isEnabled = false
        toast(R.string.update_checking)
        lifecycleScope.launch {
            val result = UpdateChecker.check(sources)
            binding.btnCheckUpdate.isEnabled = true
            val current = currentVersion()
            val newest = result.releases
                .filter { UpdateChecker.isNewer(it.tag, current) }
                .maxWithOrNull { left, right -> UpdateChecker.compareVersions(left.tag, right.tag) }
            when {
                result.reachableSources == 0 -> toast(R.string.update_check_failed)
                newest == null -> toast(R.string.update_up_to_date)
                else -> showUpdateDialog(newest)
            }
        }
    }

    private fun showUpdateDialog(release: ReleaseInfo) {
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.update_found_title, release.tag))
            .setMessage(release.notes.ifBlank { getString(R.string.update_no_notes) })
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
        val target = File(File(cacheDir, UPDATE_DIR), fileName)
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(24), dp(16), dp(24), 0)
            addView(
                progressBar,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.update_downloading)
            .setView(container)
            .setNegativeButton(android.R.string.cancel) { _, _ -> downloadJob?.cancel() }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener { progressBar.isIndeterminate = false }
        dialog.show()
        downloadJob = lifecycleScope.launch {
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
        if (!packageManager.canRequestPackageInstalls()) {
            pendingInstallFile = file
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.install_permission_title)
                .setMessage(R.string.install_permission_message)
                .setPositiveButton(R.string.action_grant) { _, _ ->
                    installPermissionLauncher.launch(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> pendingInstallFile = null }
                .show()
            return
        }
        pendingInstallFile = null
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.update_install_failed)
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            toast(R.string.no_browser)
        }
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    private companion object {
        const val UPDATE_DIR = "updates"
    }
}
