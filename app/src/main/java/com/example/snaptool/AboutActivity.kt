package com.example.snaptool

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.example.snaptool.data.AppSettings
import com.example.snaptool.databinding.ActivityAboutBinding
import com.example.snaptool.databinding.ItemRepoBinding
import com.example.snaptool.ui.applyGlassBackground
import com.example.snaptool.ui.applySystemBarInsets
import com.example.snaptool.update.UpdatePrompter
import com.example.snaptool.update.UpdateSource

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding
    private lateinit var settings: AppSettings
    private lateinit var updatePrompter: UpdatePrompter

    private val installPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            updatePrompter.onInstallPermissionResult()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        applyGlassBackground(this)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)
        settings = AppSettings(this)
        updatePrompter = UpdatePrompter(this, installPermissionLauncher)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.versionText.text = getString(R.string.about_version, currentVersion())
        binding.developerText.text = getString(R.string.about_developer, getString(R.string.developer_name))
        binding.emailText.text = getString(R.string.about_email, getString(R.string.developer_email))
        binding.emailText.setOnClickListener { sendMail() }
        binding.currentVersionText.text = getString(R.string.update_current_version, currentVersion())
        binding.repoHintText.text = getString(R.string.update_repo_hint, UpdateSource.supportedPlatforms)
        binding.btnAddRepo.setOnClickListener { addRepo() }
        binding.btnCheckUpdate.setOnClickListener {
            binding.btnCheckUpdate.isEnabled = false
            updatePrompter.check(auto = false) { binding.btnCheckUpdate.isEnabled = true }
        }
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

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }
}
