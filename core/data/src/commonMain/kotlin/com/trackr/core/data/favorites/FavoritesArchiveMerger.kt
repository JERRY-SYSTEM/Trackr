package com.trackr.core.data.favorites

import com.trackr.core.data.repository.FavoritesRepository
import com.trackr.core.model.ArchivedItem
import com.trackr.core.model.FavoriteItem
import com.trackr.core.model.FavoritesArchive
import com.trackr.core.model.GroupColor

/**
 * 一次导入的结果，用来给用户一句话交代「补了几条、跳过几条」。
 *
 * @param addedItems 新加进来的收藏条数
 * @param skippedItems 文件里有、本机也已经有（同 id）的条数
 * @param addedGroups 新建的分组数（同名的分组直接复用，不算）
 */
data class FavoritesMergeResult(
    val addedItems: Int = 0,
    val skippedItems: Int = 0,
    val addedGroups: Int = 0
) {
    val isEmpty: Boolean get() = addedItems == 0 && skippedItems == 0 && addedGroups == 0
}

/**
 * 把一份归档合并进现有收藏：**只补不改**。
 *
 * - 分组按**名字**对上：同名的复用（颜色不覆盖用户已经改过的），没有的才新建。
 * - 收藏按 id 去重：本机已有的一律跳过，不会覆盖、也不会因为「切换」语义被删掉。
 * - 顺序：仓库把新收藏插到最前，所以这里**倒着**加，加完正好是文件里的先后。
 * - 分组归属只给这次新加的收藏；本机已有的保持原分组。
 */
class FavoritesArchiveMerger(private val favorites: FavoritesRepository) {

    suspend fun merge(archive: FavoritesArchive): FavoritesMergeResult {
        val existingKeys = favorites.favoriteItems.value.mapTo(mutableSetOf()) { it.key }

        // 1. 分组：同名复用，没有才建
        val groupIdByName = favorites.favoriteGroups.value
            .associate { it.name.trim() to it.id }
            .toMutableMap()
        var addedGroups = 0
        archive.groups.forEach { group ->
            val name = group.name.trim()
            if (name.isEmpty() || groupIdByName.containsKey(name)) return@forEach
            val created = favorites.createGroup(name, GroupColor.fromKey(group.color))
            groupIdByName[name] = created.id
            addedGroups++
        }

        // 2. 收藏：本机没有的才加（同 id 的跳过，绝不覆盖）
        var addedItems = 0
        var skippedItems = 0
        val addedKeys = mutableListOf<String>()
        archive.items.forEach { item ->
            val key = item.favoriteKey() ?: return@forEach
            if (!existingKeys.add(key)) {
                skippedItems++
                return@forEach
            }
            when (item.type) {
                ArchivedItem.TYPE_LINE -> favorites.toggleFavorite(requireNotNull(item.line))
                ArchivedItem.TYPE_ROUTE -> favorites.saveRoute(requireNotNull(item.route))
                ArchivedItem.TYPE_STATION -> favorites.toggleStation(requireNotNull(item.station))
                else -> return@forEach
            }
            addedKeys += key
            addedItems++
        }

        // 3. 顺序：新加的这几条按文件里的先后排（仓库插在最前还是最后都不影响，[FavoritesRepository.move] 只重排它们占的格子）
        if (addedKeys.size > 1) favorites.move(addedKeys)

        // 4. 分组归属：只动这次新加的，本机已有的保持原分组
        archive.items.forEach { item ->
            val key = item.favoriteKey() ?: return@forEach
            if (key !in addedKeys) return@forEach
            val groupId = groupIdByName[item.group?.trim().orEmpty()] ?: return@forEach
            favorites.setGroup(key, groupId)
        }

        return FavoritesMergeResult(
            addedItems = addedItems,
            skippedItems = skippedItems,
            addedGroups = addedGroups
        )
    }

    private fun ArchivedItem.favoriteKey(): String? = when (type) {
        ArchivedItem.TYPE_LINE -> line?.let { FavoriteItem.stopKey(it.id) }
        ArchivedItem.TYPE_ROUTE -> route?.let { FavoriteItem.routeKey(it.id) }
        ArchivedItem.TYPE_STATION -> station?.let { FavoriteItem.stationKey(it.id) }
        else -> null
    }
}
