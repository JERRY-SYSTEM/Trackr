package com.trackr.feature.favorites.transfer

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.nio.charset.StandardCharsets

/**
 * Android：走 SAF（存储访问框架），不用申请存储权限，也不用管文件到底在哪。
 *
 * - 导出：`CreateDocument("application/json")` 让用户挑位置，正文在启动前先存进 [PendingContent]，
 *   结果回来时再写进去（系统选择器是异步的，正文得先带着）。
 * - 导入：`OpenDocument` 挑文件，读成 UTF-8 文本交给页面；是不是我们的文件由页面按内容判断。
 *
 * 读写都在调用方的线程（主线程）上做，但收藏文件只有几十 KB，直接写不会卡；真嫌大可挪到 IO 线程，
 * 这里保持简单，免得回调和协程生命周期打架。
 */
@Composable
actual fun rememberFavoritesFileTransfer(
    onExported: (Boolean) -> Unit,
    onImported: (String?) -> Unit
): FavoritesFileTransfer {
    val context: Context = LocalContext.current
    // 系统选择器返回前，导出的正文先寄存在这里（用普通对象，别用 MutableState，免得写一次就重组一次）
    val pending = remember { PendingContent() }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val content = pending.take()
        val written = uri != null && content != null && runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(StandardCharsets.UTF_8))
            } ?: error("openOutputStream 返回 null")
        }.isSuccess
        onExported(written)
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val text = uri?.let { picked ->
            runCatching {
                context.contentResolver.openInputStream(picked)?.use { input ->
                    input.readBytes().toString(StandardCharsets.UTF_8)
                }
            }.getOrNull()
        }
        onImported(text)
    }

    return remember(createLauncher, openLauncher) {
        object : FavoritesFileTransfer {
            override fun export(fileName: String, content: String) {
                pending.content = content
                createLauncher.launch(fileName)
            }

            override fun import() {
                // 各家文件管理器给 .json 标的 mime 不统一（application/json / octet-stream / text/plain），
                // 索性全放出来让用户自己挑；读回来再按内容判断是不是收藏文件
                openLauncher.launch(arrayOf("*/*"))
            }
        }
    }
}

/** 导出正文的临时寄存处：系统选择器返回前把内容存在这里 */
private class PendingContent {
    var content: String? = null

    fun take(): String? = content.also { content = null }
}
