package com.trackr.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 远程版本更新信息（只用于「检查更新」提示，不参与下载安装）。
 */
@Serializable
data class AppUpdateInfo(
    @SerialName("versionCode")
    val versionCode: Int,
    @SerialName("versionName")
    val versionName: String,
    @SerialName("changelog")
    val changelog: String,
    @SerialName("publishTime")
    val publishTime: String? = null
)

/**
 * 版本更新检测结果
 */
sealed interface UpdateCheckResult {
    /**
     * 发现新版本
     */
    data class HasUpdate(
        val updateInfo: AppUpdateInfo
    ) : UpdateCheckResult

    /**
     * 当前已是最新版本
     */
    data class UpToDate(
        val currentVersionName: String
    ) : UpdateCheckResult

    /**
     * 检查更新失败
     */
    data class Error(
        val message: String,
        val cause: Throwable? = null
    ) : UpdateCheckResult
}
