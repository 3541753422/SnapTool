package com.example.snaptool.update

import java.net.URLEncoder

enum class RepoHost(val label: String, val domain: String) {
    GITHUB("GitHub", "github.com"),
    GITEE("Gitee", "gitee.com"),
    GITCODE("GitCode", "gitcode.com"),
    GITLAB("GitLab", "gitlab.com"),
    GITEA("Gitea", "gitea.com")
}

data class UpdateSource(val host: RepoHost, val owner: String, val repo: String) {

    val pageUrl: String get() = "https://${host.domain}/$owner/$repo"

    val repoApi: String
        get() = when (host) {
            RepoHost.GITHUB -> "https://api.github.com/repos/$owner/$repo"
            RepoHost.GITEE -> "https://gitee.com/api/v5/repos/$owner/$repo"
            RepoHost.GITCODE -> "https://api.gitcode.com/api/v5/repos/$owner/$repo"
            RepoHost.GITLAB -> "https://gitlab.com/api/v4/projects/" +
                URLEncoder.encode("$owner/$repo", "UTF-8")
            RepoHost.GITEA -> "https://gitea.com/api/v1/repos/$owner/$repo"
        }

    val latestReleaseApi: String
        get() = if (host == RepoHost.GITLAB) "$repoApi/releases?per_page=1" else "$repoApi/releases/latest"

    companion object {
        val DEFAULT_REPOS: List<String> = listOf(
            "https://github.com/3541753422/SnapTool",
            "https://gitee.com/fragmentary-shadow/SnapTool",
            "https://gitcode.com/suiying112/SnapTool",
            "https://gitlab.com/3541753422/snaptool",
            "https://gitea.com/suiying1120/SnapTool"
        )

        val supportedPlatforms: String get() = RepoHost.entries.joinToString(" / ") { it.label }

        fun parse(input: String): UpdateSource? {
            val trimmed = input.trim().removeSuffix("/")
            val withoutScheme = trimmed.substringAfter("://", trimmed)
            val domain = withoutScheme.substringBefore('/').lowercase()
            val host = RepoHost.entries.firstOrNull { it.domain == domain } ?: return null
            val segments = withoutScheme.substringAfter('/', "").split('/')
            if (segments.size != 2 || segments.any { it.isEmpty() }) return null
            return UpdateSource(host, segments[0], segments[1].removeSuffix(".git"))
        }
    }
}
