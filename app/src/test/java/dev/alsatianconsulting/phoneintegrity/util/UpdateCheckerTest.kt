package dev.alsatianconsulting.phoneintegrity.util

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun normalizesOwnerRepoAndGithubUrl() {
        assertEquals("Owner/Repo", UpdateChecker.normalizeRepo("Owner/Repo"))
        assertEquals("Owner/Repo", UpdateChecker.normalizeRepo("https://github.com/Owner/Repo"))
        assertEquals(null, UpdateChecker.normalizeRepo(""))
        assertEquals(null, UpdateChecker.normalizeRepo("Owner"))
    }

    @Test
    fun comparesSemanticVersionsAndTags() {
        assertTrue(UpdateChecker.isNewerVersion("0.1.0", "v0.1.1"))
        assertTrue(UpdateChecker.isNewerVersion("0.1.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("0.1.0", "v0.1.0"))
        assertFalse(UpdateChecker.isNewerVersion("0.2.0", "v0.1.9"))
    }

    @Test
    fun missingRepoReturnsNotConfiguredWithoutFetching() = runTest {
        val result = UpdateChecker.check("", "0.1.0") {
            error("fetch should not be called")
        }

        assertEquals(UpdateCheckResult.Status.NotConfigured, result.status)
        assertTrue(result.message.contains("Production GitHub repository is not configured"))
    }

    @Test
    fun parsesLatestReleaseResponse() = runTest {
        val result = UpdateChecker.check("AlsatianConsulting/PhoneIntegrity", "0.1.0") { url ->
            assertEquals("https://api.github.com/repos/AlsatianConsulting/PhoneIntegrity/releases/latest", url)
            """{"tag_name":"v0.2.0","html_url":"https://github.com/AlsatianConsulting/PhoneIntegrity/releases/tag/v0.2.0"}"""
        }

        assertEquals(UpdateCheckResult.Status.UpdateAvailable, result.status)
        assertEquals("0.2.0", result.latestVersion)
        assertTrue(result.message.contains("Update available"))
    }

    @Test
    fun reportsLatestVersionWhenNoUpdateExists() = runTest {
        val result = UpdateChecker.check("AlsatianConsulting/PhoneIntegrity", "0.2.0") {
            """{"tag_name":"v0.2.0","html_url":"https://github.com/AlsatianConsulting/PhoneIntegrity/releases/tag/v0.2.0"}"""
        }

        assertEquals(UpdateCheckResult.Status.UpToDate, result.status)
        assertEquals("You are running the latest version.", result.message)
    }
}
