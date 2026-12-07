package com.trackr.feature.favorites.transfer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * iOS：`UIDocumentPickerViewController` 还没接（和语音输入一样排在第 36 步）。
 *
 * 先给一个「什么都不做」的实现：点导出 / 导入会立刻回调失败，页面提示「这个平台还没做」，
 * 而不是假装成功让用户以为文件已经存下来了。
 */
@Composable
actual fun rememberFavoritesFileTransfer(
    onExported: (Boolean) -> Unit,
    onImported: (String?) -> Unit
): FavoritesFileTransfer = remember {
    object : FavoritesFileTransfer {
        override fun export(fileName: String, content: String) = onExported(false)
        override fun import() = onImported(null)
    }
}
