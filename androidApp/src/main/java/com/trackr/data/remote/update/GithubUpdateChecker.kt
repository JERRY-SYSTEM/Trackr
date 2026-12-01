package com.trackr.data.remote.update

import com.trackr.core.domain.platform.UpdateChecker
import com.trackr.core.model.AppUpdateInfo
import com.trackr.core.model.UpdateCheckResult
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * 基于 GitHub / CDN 的应用更新检测器（只在 Android，重构计划 §2.9）。
 *
 * 只回答「有没有新版本」：拿到结果后由关于页弹窗提示，用户点「确认」就关掉，
 * 不下载安装包、不跳浏览器、不强制更新。
 */
class GithubUpdateChecker(
    private val httpClient: HttpClient,
    private val endpointUrls: List<String> = DEFAULT_ENDPOINTS,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }
) : UpdateChecker {

    companion object {
        /**
         * 本项目自己的发布通道。`update-v2` 分支的 `update.json` 由
         * `.github/workflows/update-branch.yml` 在发版时自动覆盖。
         */
        val DEFAULT_ENDPOINTS = listOf(
            "https://raw.githubusercontent.com/ZYouXPro/Trackr/update-v2/update.json",
            "https://fastly.jsdelivr.net/gh/ZYouXPro/Trackr@update-v2/update.json",
            "https://cdn.jsdelivr.net/gh/ZYouXPro/Trackr@update-v2/update.json"
        )
    }

    override suspend fun checkForUpdates(
        currentVersionCode: Int,
        currentVersionName: String
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        // 各源的缓存可能不同步；不能把第一个有效响应当成最新版本（#36）。
        // 并发查询避免不可达的源逐个累加超时；同版本保留 endpointUrls 中靠前的源。
        val results = endpointUrls.map { url ->
            async {
                try {
                    Result.success(fetchUpdateInfo(url, currentVersionName))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Result.failure<AppUpdateInfo>(e)
                }
            }
        }.awaitAll()
        val newest = results.mapNotNull { it.getOrNull() }.maxByOrNull { it.versionCode }

        if (newest != null) {
            return@withContext if (newest.versionCode > currentVersionCode) {
                UpdateCheckResult.HasUpdate(updateInfo = newest)
            } else {
                UpdateCheckResult.UpToDate(currentVersionName)
            }
        }

        val lastException = results.lastOrNull()?.exceptionOrNull()
        UpdateCheckResult.Error(
            message = lastException?.localizedMessage ?: "未能连接到更新服务器，请检查网络后重试",
            cause = lastException
        )
    }

    private suspend fun fetchUpdateInfo(url: String, currentVersionName: String): AppUpdateInfo {
        val response = httpClient.get(url) {
            header("User-Agent", "Trackr-Android-App/$currentVersionName")
            header("Cache-Control", "no-cache")
        }
        if (!response.status.isSuccess()) {
            throw IOException("HTTP ${response.status.value}: ${response.status.description}")
        }

        val bodyString = response.bodyAsText()
        if (bodyString.isBlank()) {
            throw IOException("Empty response body from $url")
        }

        return json.decodeFromString<AppUpdateInfo>(bodyString)
    }
}
