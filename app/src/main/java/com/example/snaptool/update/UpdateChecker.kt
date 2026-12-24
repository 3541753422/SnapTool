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

data class UpdateCheckResult(val releases: List<ReleaseInfo>, val reachableSources: Int)

object UpdateChecker {

    private const val CONNECT_TIMEOUT_MS = 15000
    private const val READ_TIMEOUT_MS = 15000
    private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
    private const val USER_AGENT = "SnapTool-UpdateCheck"

    suspend fun check(sources: List<UpdateSource>): UpdateCheckResult = withContext(Dispatchers.IO) {
        val releases = mutableListOf<ReleaseInfo>()
        var reachable = 0
        for (source in sources) {
            try {
                val release = fetchLatest(source)
                reachable++
                if (release != null) releases += release
            } catch (e: Exception) {
                // 单个来源不可达时继续检查其余来源
            }
        }
        UpdateCheckResult(releases, reachable)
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

    fun selectNewest(releases: List<ReleaseInfo>, currentVersion: String): ReleaseInfo? =
        releases.filter { isNewer(it.tag, currentVersion) }.maxWithOrNull { left, right ->
            val byVersion = compareVersions(left.tag, right.tag)
            if (byVersion != 0) byVersion else hostRank(right.source.host) - hostRank(left.source.host)
        }

    // 同一版本在多个仓库同时存在时，按此顺序取下载源（数值越小优先级越高）
    private fun hostRank(host: RepoHost): Int = when (host) {
        RepoHost.GITCODE -> 0
        RepoHost.GITHUB -> 1
        RepoHost.GITEE -> 2
        RepoHost.GITLAB -> 3
        RepoHost.GITEA -> 4
    }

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

    private fun fetchLatest(source: UpdateSource): ReleaseInfo? {
        val connection = open(source.latestReleaseApi, acceptJson = true)
        val (status, response) = try {
            val code = connection.responseCode
            val text = if (code in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                ""
            }
            code to text
        } finally {
            connection.disconnect()
        }
        // 仓库没有发布时 GitCode 返回 400，其余平台返回 404。Gitee 与 GitCode 的仓库接口匿名不可用，
        // 无法确认仓库是否存在，直接视为暂无发布；其余平台再确认一次，区分仓库地址写错的情况
        if (status == 404 || (source.host == RepoHost.GITCODE && status == 400)) {
            if (source.host == RepoHost.GITEE || source.host == RepoHost.GITCODE) return null
            if (!repoExists(source)) throw IOException("Repository not found: ${source.pageUrl}")
            return null
        }
        if (status !in 200..299) throw IOException("HTTP $status")
        if (source.host == RepoHost.GITLAB) {
            val releases = JSONArray(response)
            if (releases.length() == 0) return null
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

    private fun repoExists(source: UpdateSource): Boolean {
        val connection = open(source.repoApi, acceptJson = true)
        return try {
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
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
