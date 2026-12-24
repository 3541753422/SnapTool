package com.example.snaptool.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class ReleaseInfo(
    val source: UpdateSource,
    val tag: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?
)

object UpdateChecker {

    private const val CONNECT_TIMEOUT_MS = 15000
    private const val READ_TIMEOUT_MS = 15000
    private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
    private const val USER_AGENT = "SnapTool-UpdateCheck"

    suspend fun check(sources: List<UpdateSource>): List<ReleaseInfo> = withContext(Dispatchers.IO) {
        sources.mapNotNull { source -> runCatching { fetchLatest(source) }.getOrNull() }
    }

    suspend fun download(url: String, target: File, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val connection = open(url)
            try {
                if (connection.responseCode !in 200..299) {
                    throw IOException("HTTP ${connection.responseCode}")
                }
                val total = connection.contentLengthLong
                target.parentFile?.mkdirs()
                var downloaded = 0L
                var lastPercent = -1
                try {
                    connection.inputStream.use { input ->
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (total > 0) {
                                    val percent = (downloaded * 100 / total).toInt()
                                    if (percent != lastPercent) {
                                        lastPercent = percent
                                        withContext(Dispatchers.Main) { onProgress(percent) }
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    target.delete()
                    throw e
                }
                target
            } finally {
                connection.disconnect()
            }
        }

    fun isNewer(tag: String, currentVersion: String): Boolean = compareVersions(tag, currentVersion) > 0

    fun compareVersions(left: String, right: String): Int {
        val leftParts = versionParts(left)
        val rightParts = versionParts(right)
        for (i in 0 until maxOf(leftParts.size, rightParts.size)) {
            val diff = leftParts.getOrElse(i) { 0 } - rightParts.getOrElse(i) { 0 }
            if (diff != 0) return diff
        }
        return 0
    }

    private fun versionParts(version: String): List<Int> = version.trim()
        .removePrefix("v")
        .removePrefix("V")
        .split('.', '-', '_')
        .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    private fun fetchLatest(source: UpdateSource): ReleaseInfo {
        val response = open(source.latestReleaseApi, acceptJson = true).let { connection ->
            try {
                if (connection.responseCode !in 200..299) {
                    throw IOException("HTTP ${connection.responseCode}")
                }
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
        if (source.host == RepoHost.GITLAB) {
            val releases = JSONArray(response)
            if (releases.length() == 0) throw IOException("No release in ${source.pageUrl}")
            val json = releases.getJSONObject(0)
            val links = json.optJSONObject("assets")?.optJSONArray("links")
            return ReleaseInfo(
                source = source,
                tag = json.getString("tag_name"),
                notes = json.optString("description"),
                pageUrl = json.optJSONObject("_links")?.optString("self").orEmpty()
                    .ifEmpty { source.pageUrl },
                apkUrl = findApkUrl(links, "url", "direct_asset_url")
            )
        }
        val json = JSONObject(response)
        return ReleaseInfo(
            source = source,
            tag = json.getString("tag_name"),
            notes = json.optString("body"),
            pageUrl = json.optString("html_url").ifEmpty { source.pageUrl },
            apkUrl = findApkUrl(json.optJSONArray("assets"), "browser_download_url")
        )
    }

    private fun findApkUrl(assets: JSONArray?, vararg urlKeys: String): String? {
        if (assets == null) return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (!asset.optString("name").endsWith(".apk", ignoreCase = true)) continue
            for (key in urlKeys) {
                val url = asset.optString(key)
                if (url.isNotEmpty()) return url
            }
        }
        return null
    }

    private fun open(url: String, acceptJson: Boolean = false): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            if (acceptJson) setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
}
