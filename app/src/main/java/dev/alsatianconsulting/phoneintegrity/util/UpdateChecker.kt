package dev.alsatianconsulting.phoneintegrity.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

data class UpdateCheckResult(
    val status: Status,
    val currentVersion: String,
    val latestVersion: String? = null,
    val releaseUrl: String? = null,
    val message: String
) {
    enum class Status {
        NotConfigured,
        UpToDate,
        UpdateAvailable,
        Failed
    }
}

object UpdateChecker {
    fun normalizeRepo(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isBlank()) return null
        val withoutUrl = trimmed
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix("/")
        val parts = withoutUrl.split("/")
        if (parts.size != 2 || parts.any { it.isBlank() }) return null
        return "${parts[0]}/${parts[1]}"
    }

    fun latestReleaseApiUrl(repo: String): String =
        "https://api.github.com/repos/$repo/releases/latest"

    fun latestReleasePageUrl(repo: String): String =
        "https://github.com/$repo/releases/latest"

    fun isNewerVersion(current: String, latestTag: String): Boolean {
        val currentParts = versionParts(current)
        val latestParts = versionParts(latestTag)
        val max = maxOf(currentParts.size, latestParts.size)
        for (index in 0 until max) {
            val currentPart = currentParts.getOrElse(index) { 0 }
            val latestPart = latestParts.getOrElse(index) { 0 }
            if (latestPart != currentPart) return latestPart > currentPart
        }
        return false
    }

    suspend fun check(
        configuredRepo: String,
        currentVersion: String,
        fetch: suspend (String) -> String = ::fetchUrl
    ): UpdateCheckResult {
        val repo = normalizeRepo(configuredRepo)
            ?: return UpdateCheckResult(
                status = UpdateCheckResult.Status.NotConfigured,
                currentVersion = currentVersion,
                message = "Production GitHub repository is not configured. Provide OWNER/REPO before wiring release checks."
            )
        return runCatching {
            val body = fetch(latestReleaseApiUrl(repo))
            val json = AppJson.instance.parseToJsonElement(body).jsonObject
            val latestTag = json["tag_name"]?.jsonPrimitive?.content.orEmpty()
            val releaseUrl = json["html_url"]?.jsonPrimitive?.content
                ?: latestReleasePageUrl(repo)
            val latestVersion = latestTag.removePrefix("v")
            if (latestVersion.isBlank()) error("Release tag missing")
            if (isNewerVersion(currentVersion, latestVersion)) {
                UpdateCheckResult(
                    status = UpdateCheckResult.Status.UpdateAvailable,
                    currentVersion = currentVersion,
                    latestVersion = latestVersion,
                    releaseUrl = releaseUrl,
                    message = "Update available. Current version: $currentVersion. Latest version: $latestVersion. Release: $releaseUrl"
                )
            } else {
                UpdateCheckResult(
                    status = UpdateCheckResult.Status.UpToDate,
                    currentVersion = currentVersion,
                    latestVersion = latestVersion,
                    releaseUrl = releaseUrl,
                    message = "You are running the latest version."
                )
            }
        }.getOrElse {
            UpdateCheckResult(
                status = UpdateCheckResult.Status.Failed,
                currentVersion = currentVersion,
                message = "Unable to check for updates. Check your internet connection or try again later."
            )
        }
    }

    private fun versionParts(value: String): List<Int> =
        value.trim()
            .removePrefix("v")
            .substringBefore("-")
            .split(".")
            .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    private suspend fun fetchUrl(url: String): String = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
