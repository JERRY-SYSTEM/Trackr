package com.trackr.data.remote.update

import com.trackr.core.model.UpdateCheckResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GithubUpdateCheckerTest {

    @Test
    fun checkForUpdates_whenNewVersionAvailable_returnsHasUpdate() = runTest {
        val jsonPayload = """
            {
                "versionCode": 3,
                "versionName": "0.0.3",
                "minSupportedVersionCode": 1,
                "changelog": "新特性 1\n新特性 2",
                "downloadUrl": "https://github.com/ZYouXPro/Trackr/releases/tag/v0.0.3",
                "publishTime": "2026-10-30",
                "forceUpdate": false
            }
        """.trimIndent()

        val client = clientReturning(jsonPayload)

        val checker = GithubUpdateChecker(httpClient = client, endpointUrls = listOf("https://example.com/update.json"))
        val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

        assertTrue(result is UpdateCheckResult.HasUpdate)
        val hasUpdate = result as UpdateCheckResult.HasUpdate
        assertEquals(3, hasUpdate.updateInfo.versionCode)
        assertEquals("0.0.3", hasUpdate.updateInfo.versionName)
        assertEquals("新特性 1\n新特性 2", hasUpdate.updateInfo.changelog)
        assertEquals("2026-10-30", hasUpdate.updateInfo.publishTime)
    }

    @Test
    fun checkForUpdates_whenAlreadyLatestVersion_returnsUpToDate() = runTest {
        val jsonPayload = """
            {
                "versionCode": 2,
                "versionName": "0.0.2",
                "changelog": "当前版本",
                "downloadUrl": "https://github.com/ZYouXPro/Trackr/releases"
            }
        """.trimIndent()

        val checker = GithubUpdateChecker(
            httpClient = clientReturning(jsonPayload),
            endpointUrls = listOf("https://example.com/update.json")
        )
        val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

        assertTrue(result is UpdateCheckResult.UpToDate)
        assertEquals("0.0.2", (result as UpdateCheckResult.UpToDate).currentVersionName)
    }

    @Test
    fun checkForUpdates_whenFirstEndpointFails_fallsBackToNextEndpoint() = runTest {
        // 并发请求，用 URL 区分源，不能用调用计数
        val client = HttpClient(MockEngine { request ->
            if (request.url.toString().contains("a.example.com")) {
                respond("boom", HttpStatusCode.InternalServerError)
            } else {
                respondJson(releasePayload(3))
            }
        })

        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = listOf("https://a.example.com/u.json", "https://b.example.com/u.json")
            )
            val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

            assertTrue(result is UpdateCheckResult.HasUpdate)
            assertEquals(3, (result as UpdateCheckResult.HasUpdate).updateInfo.versionCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun checkForUpdates_whenAllEndpointsFail_returnsError() = runTest {
        val client = HttpClient(MockEngine { _ -> respond("", HttpStatusCode.ServiceUnavailable) })
        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = listOf("https://a.example.com/u.json", "https://b.example.com/u.json")
            )
            val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

            assertTrue(result is UpdateCheckResult.Error)
        } finally {
            client.close()
        }
    }

    @Test
    fun checkForUpdates_whenFirstSourceHasIntermediateVersion_returnsNewestVersion() = runTest {
        val payloads = listOf(releasePayload(3), releasePayload(5))
        val client = clientReturningPerUrl(payloads)

        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = payloads.indices.map { "https://example.com/$it" }
            )
            val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

            assertEquals(5, (result as UpdateCheckResult.HasUpdate).updateInfo.versionCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun checkForUpdates_whenFirstSourceSaysUpToDate_stillChecksForNewerVersion() = runTest {
        val payloads = listOf(releasePayload(2), releasePayload(4))
        val client = clientReturningPerUrl(payloads)

        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = payloads.indices.map { "https://example.com/$it" }
            )
            val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

            assertEquals(4, (result as UpdateCheckResult.HasUpdate).updateInfo.versionCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun checkForUpdates_whenLaterSourcesAreOlderOrFail_keepsNewestValidResponse() = runTest {
        val client = HttpClient(MockEngine { request ->
            when (request.url.toString()) {
                "https://example.com/0" -> respondJson(releasePayload(6))
                "https://example.com/1" -> respondJson(releasePayload(3))
                else -> respond("", HttpStatusCode.NotFound)
            }
        })

        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = listOf("https://example.com/0", "https://example.com/1", "https://example.com/2")
            )
            val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

            assertEquals(6, (result as UpdateCheckResult.HasUpdate).updateInfo.versionCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun checkForUpdates_whenNewestResponseIsInvalid_usesValidRelease() = runTest {
        val client = HttpClient(MockEngine { request ->
            if (request.url.toString() == "https://example.com/0") {
                respond("{ not json", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            } else {
                respondJson(releasePayload(4))
            }
        })

        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = listOf("https://example.com/0", "https://example.com/1")
            )
            val result = checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2")

            assertEquals(4, (result as UpdateCheckResult.HasUpdate).updateInfo.versionCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun checkForUpdates_whenCancelled_cancelsAllSourceRequests() = runBlocking {
        val requested = java.util.concurrent.atomic.AtomicInteger(0)
        val cancelled = java.util.concurrent.atomic.AtomicInteger(0)
        val entered = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine { _ ->
            if (requested.incrementAndGet() == 2) entered.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                cancelled.incrementAndGet()
            }
        })
        try {
            val checker = GithubUpdateChecker(
                httpClient = client,
                endpointUrls = listOf("https://a.example.com/u.json", "https://b.example.com/u.json")
            )

            val job = launch(Dispatchers.Default) { checker.checkForUpdates(currentVersionCode = 2, currentVersionName = "0.0.2") }
            withTimeout(2_000L) { entered.await() }
            job.cancelAndJoin()

            assertTrue(job.isCancelled)
            assertEquals(2, requested.get())
            assertEquals(2, cancelled.get())
        } finally {
            client.close()
        }
    }

    /**
     * 服务端多发的字段（minSupportedVersionCode / downloadUrl / downloadUrls / forceUpdate）现在都不参与解析，
     * 保留在 payload 里正好验证 `ignoreUnknownKeys`。
     */
    private fun releasePayload(versionCode: Int) = """
        {
            "versionCode": $versionCode,
            "versionName": "0.1.${versionCode - 4}",
            "changelog": "Release $versionCode",
            "minSupportedVersionCode": 1,
            "downloadUrl": "https://github.com/ZYouXPro/Trackr/releases/tag/v0.1.${versionCode - 4}",
            "downloadUrls": {
                "arm64-v8a": "https://github.com/ZYouXPro/Trackr/releases/download/v0.1.${versionCode - 4}/arm64.apk"
            }
        }
    """.trimIndent()

    private fun MockRequestHandleScope.respondJson(jsonPayload: String) =
        respond(jsonPayload, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun clientReturning(jsonPayload: String): HttpClient =
        HttpClient(MockEngine { _ -> respondJson(jsonPayload) })

    private fun clientReturningPerUrl(payloads: List<String>): HttpClient =
        HttpClient(MockEngine { request ->
            val index = request.url.toString().substringAfterLast('/').toInt()
            respondJson(payloads[index])
        })
}
