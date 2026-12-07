package com.trackr.core.data.favorites

import com.trackr.core.model.ArchivedGroup
import com.trackr.core.model.ArchivedItem
import com.trackr.core.model.FavoriteGroup
import com.trackr.core.model.FavoriteItem
import com.trackr.core.model.FavoritesArchive
import kotlinx.serialization.json.Json

/**
 * 收藏备份（[FavoritesArchive]）的编解码。
 *
 * 读不懂就返回 null，让页面给用户一句「文件不对」，不要抛异常打断页面。
 * 结构定义在 `:core:model`（那边有序列化插件），这里只负责拼 / 解 JSON。
 */
object FavoritesArchiveCodec {

    private val writeJson = Json {
        prettyPrint = true
        encodeDefaults = false
        ignoreUnknownKeys = true
    }

    private val readJson = Json {
        ignoreUnknownKeys = true
    }

    /**
     * 把当前收藏和分组写成一份归档。
     *
     * 分组的 id 换成名字；路线里的 `customGroupId` 清掉——那是本机的旧 id，导到别的手机上只会指向不存在的分组。
     */
    fun encode(
        items: List<FavoriteItem>,
        groups: List<FavoriteGroup>,
        exportedAtMillis: Long
    ): String {
        val groupNameById = groups.associate { it.id to it.name }
        val archive = FavoritesArchive(
            exportedAtMillis = exportedAtMillis,
            groups = groups.map { ArchivedGroup(name = it.name, color = it.colorKey) },
            items = items.mapNotNull { item ->
                when (item) {
                    is FavoriteItem.Stop -> ArchivedItem(
                        type = ArchivedItem.TYPE_LINE,
                        group = item.groupId?.let(groupNameById::get),
                        line = item.stop
                    )

                    is FavoriteItem.Route -> ArchivedItem(
                        type = ArchivedItem.TYPE_ROUTE,
                        group = item.groupId?.let(groupNameById::get),
                        route = item.route.copy(customGroupId = null)
                    )

                    is FavoriteItem.Station -> ArchivedItem(
                        type = ArchivedItem.TYPE_STATION,
                        group = item.groupId?.let(groupNameById::get),
                        station = item.station
                    )
                }
            }
        )
        return writeJson.encodeToString(FavoritesArchive.serializer(), archive)
    }

    /** 读一份归档；不是合法 JSON、结构不对、或 schema 比本版本新，都返回 null。 */
    fun decode(text: String): FavoritesArchive? {
        val archive = runCatching {
            readJson.decodeFromString(FavoritesArchive.serializer(), text)
        }.getOrNull() ?: return null
        if (archive.schema > FavoritesArchive.SCHEMA) return null
        // 至少得有一条能认出来的收藏或一个分组，否则当成「不是我们的文件」
        return archive.takeIf { candidate ->
            candidate.groups.isNotEmpty() || candidate.items.any(::isRecognizable)
        }
    }

    private fun isRecognizable(item: ArchivedItem): Boolean = when (item.type) {
        ArchivedItem.TYPE_LINE -> item.line != null
        ArchivedItem.TYPE_ROUTE -> item.route != null
        ArchivedItem.TYPE_STATION -> item.station != null
        else -> false
    }
}
