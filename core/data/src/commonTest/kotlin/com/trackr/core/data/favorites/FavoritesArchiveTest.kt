package com.trackr.core.data.favorites

import com.trackr.core.model.ArchivedGroup
import com.trackr.core.model.ArchivedItem
import com.trackr.core.model.FavoriteGroup
import com.trackr.core.model.FavoriteItem
import com.trackr.core.model.FavoriteStation
import com.trackr.core.model.FavoriteStationLine
import com.trackr.core.model.FavoritesArchive
import com.trackr.core.model.GroupColor
import com.trackr.core.model.TransitGroup
import com.trackr.core.testing.FakeFavoritesRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 收藏备份（导出 / 导入）：编解码 + 合并去重 */
class FavoritesArchiveTest {

    private fun line(id: String, stopName: String = "科技园站") = FavoriteStationLine(
        id = id,
        cityId = "034",
        cityName = "上海",
        lineId = "L325",
        lineName = "325路",
        startStop = "起点站",
        endStop = "终点站",
        targetStopId = "stop_$id",
        targetStopName = stopName,
        targetOrder = 3
    )

    private fun route(id: String, name: String) = TransitGroup(id = id, name = name)

    private fun station(id: String) = FavoriteStation(
        id = id,
        cityId = "034",
        stopName = "人民广场",
        stopId = "stop_$id"
    )

    private fun group(id: String, name: String) = FavoriteGroup(id = id, name = name)

    // ---- 编解码 ----

    @Test
    fun encode_thenDecode_keepsItemsAndUsesGroupNames() {
        val items = listOf(
            FavoriteItem.Stop(line("s1"), groupId = "g1", sortOrder = 0),
            FavoriteItem.Route(route("r1", "家 → 公司"), groupId = null, sortOrder = 1),
            FavoriteItem.Station(station("st1"), groupId = "g1", sortOrder = 2)
        )
        val groups = listOf(group("g1", "通勤").withColor(GroupColor.Preset.BLUE))

        val json = FavoritesArchiveCodec.encode(items, groups, exportedAtMillis = 1_700_000_000_000L)
        val decoded = assertNotNull(FavoritesArchiveCodec.decode(json))

        assertEquals(1, decoded.schema)
        assertEquals(listOf("通勤"), decoded.groups.map { it.name })
        assertEquals(GroupColor.Preset.BLUE.key, decoded.groups.single().color)
        assertEquals(
            listOf(ArchivedItem.TYPE_LINE, ArchivedItem.TYPE_ROUTE, ArchivedItem.TYPE_STATION),
            decoded.items.map { it.type }
        )
        // 分组引用的是名字，不是本机 id
        assertEquals(listOf("通勤", null, "通勤"), decoded.items.map { it.group })
        assertEquals("科技园站", decoded.items.first().line?.targetStopName)
        // 路线里的本机旧分组 id 不写进文件
        assertNull(decoded.items[1].route?.customGroupId)
    }

    @Test
    fun decode_rejectsGarbage() {
        assertNull(FavoritesArchiveCodec.decode("不是 json"))
        assertNull(FavoritesArchiveCodec.decode("""{"schema":1,"items":[]}"""))
        assertNull(FavoritesArchiveCodec.decode("""{"schema":99,"items":[{"type":"line"}]}"""))
    }

    // ---- 合并 ----

    @Test
    fun merge_addsNewItemsAndSkipsDuplicates() = runTest {
        val repository = FakeFavoritesRepository(
            initialFavorites = listOf(line("s1")),
            initialRoutes = listOf(route("r1", "家 → 公司"))
        )
        val archive = FavoritesArchive(
            items = listOf(
                ArchivedItem(type = ArchivedItem.TYPE_LINE, line = line("s1")),
                ArchivedItem(type = ArchivedItem.TYPE_LINE, line = line("s2")),
                ArchivedItem(type = ArchivedItem.TYPE_ROUTE, route = route("r1", "家 → 公司")),
                ArchivedItem(type = ArchivedItem.TYPE_ROUTE, route = route("r2", "公司 → 家")),
                ArchivedItem(type = ArchivedItem.TYPE_STATION, station = station("st1"))
            )
        )

        val result = FavoritesArchiveMerger(repository).merge(archive)

        assertEquals(3, result.addedItems)
        assertEquals(2, result.skippedItems)
        assertEquals(
            setOf(
                FavoriteItem.stopKey("s1"),
                FavoriteItem.stopKey("s2"),
                FavoriteItem.routeKey("r1"),
                FavoriteItem.routeKey("r2"),
                FavoriteItem.stationKey("st1")
            ),
            repository.favoriteItems.value.map { it.key }.toSet()
        )
    }

    @Test
    fun merge_reusesGroupWithSameName_andCreatesMissingOne() = runTest {
        val repository = FakeFavoritesRepository(
            initialGroups = listOf(group("g1", "通勤").withColor(GroupColor.Preset.RED))
        )
        val archive = FavoritesArchive(
            groups = listOf(
                ArchivedGroup(name = "通勤", color = GroupColor.Preset.BLUE.key),
                ArchivedGroup(name = "周末", color = GroupColor.Preset.GREEN.key)
            ),
            items = listOf(
                ArchivedItem(type = ArchivedItem.TYPE_LINE, group = "通勤", line = line("s1")),
                ArchivedItem(type = ArchivedItem.TYPE_LINE, group = "周末", line = line("s2"))
            )
        )

        val result = FavoritesArchiveMerger(repository).merge(archive)

        assertEquals(1, result.addedGroups)
        assertEquals(listOf("通勤", "周末"), repository.favoriteGroups.value.map { it.name })
        // 同名分组复用，颜色保持用户已经改过的那个
        assertEquals(GroupColor.Preset.RED, repository.favoriteGroups.value.first { it.name == "通勤" }.color)
        assertEquals(GroupColor.Preset.GREEN, repository.favoriteGroups.value.first { it.name == "周末" }.color)
    }

    @Test
    fun merge_assignsGroupOnlyToNewlyAddedItems() = runTest {
        val repository = FakeFavoritesRepository(
            initialFavorites = listOf(line("s1")),
            initialGroups = listOf(group("g1", "通勤"))
        )
        // 本机已有的 s1 是不分组；文件里它属于「通勤」，导入不能把它挪走
        val archive = FavoritesArchive(
            items = listOf(
                ArchivedItem(type = ArchivedItem.TYPE_LINE, group = "通勤", line = line("s1")),
                ArchivedItem(type = ArchivedItem.TYPE_LINE, group = "通勤", line = line("s2"))
            )
        )

        FavoritesArchiveMerger(repository).merge(archive)

        val items = repository.favoriteItems.value.associateBy { it.key }
        assertNull(items.getValue(FavoriteItem.stopKey("s1")).groupId)
        assertEquals("g1", items.getValue(FavoriteItem.stopKey("s2")).groupId)
    }

    @Test
    fun merge_keepsFileOrder() = runTest {
        val repository = FakeFavoritesRepository()
        val archive = FavoritesArchive(
            items = listOf("s1", "s2", "s3").map {
                ArchivedItem(type = ArchivedItem.TYPE_LINE, line = line(it))
            }
        )

        FavoritesArchiveMerger(repository).merge(archive)

        assertEquals(
            listOf(FavoriteItem.stopKey("s1"), FavoriteItem.stopKey("s2"), FavoriteItem.stopKey("s3")),
            repository.favoriteItems.value.map { it.key }
        )
    }

    @Test
    fun merge_withNothingNew_reportsSkippedOnly() = runTest {
        val repository = FakeFavoritesRepository(initialFavorites = listOf(line("s1")))
        val archive = FavoritesArchive(
            items = listOf(ArchivedItem(type = ArchivedItem.TYPE_LINE, line = line("s1")))
        )

        val result = FavoritesArchiveMerger(repository).merge(archive)

        assertTrue(result.addedItems == 0)
        assertEquals(1, result.skippedItems)
    }
}
