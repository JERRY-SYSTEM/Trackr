package com.trackr.feature.favorites.transfer

import androidx.compose.runtime.Composable
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * 收藏的导入 / 导出要落在「系统的文件选择器」上，而那是各平台自己的东西
 * （Android：SAF `ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`；iOS：`UIDocumentPickerViewController`），
 * 并且 Android 拿结果必须挂在 Activity 上，所以这里按页面 `remember` 一个平台实现，和搜索页的语音输入同一套做法。
 *
 * 页面只负责「拿到 / 给出文本」：编码解码和合并都在 [FavoritesArchiveCodec] / [FavoritesArchiveMerger]。
 */
interface FavoritesFileTransfer {

    /** 让用户挑个位置存成 [fileName]；结果回调 [onExported]（true = 写成功，false = 取消或失败） */
    fun export(fileName: String, content: String)

    /** 让用户挑一个文件读回来；结果回调 [onImported]（文件内容；取消或读不了为 null） */
    fun import()
}

/**
 * 当前平台的导入导出实现。回调在 remember 时就固定下来，页面用它们更新状态 / 弹提示。
 *
 * @param onExported true = 已写出；false = 用户取消或写入失败
 * @param onImported 文件全文；null = 用户取消或读不出来
 */
@Composable
expect fun rememberFavoritesFileTransfer(
    onExported: (Boolean) -> Unit,
    onImported: (String?) -> Unit
): FavoritesFileTransfer

/** 导出文件名：`Trackr-favorites-20261207-0130.json`（不含路径分隔符，两个平台都能直接用） */
internal fun favoritesExportFileName(nowMillis: Long): String {
    val local = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(TimeZone.currentSystemDefault())
    fun Int.two() = toString().padStart(2, '0')
    return "Trackr-favorites-${local.year}${local.monthNumber.two()}${local.dayOfMonth.two()}" +
        "-${local.hour.two()}${local.minute.two()}.json"
}
