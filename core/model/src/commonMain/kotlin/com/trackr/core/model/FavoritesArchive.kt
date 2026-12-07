package com.trackr.core.model

import kotlinx.serialization.Serializable

/**
 * 收藏导出文件（schema 1）：`编辑收藏 → ⋮ → 导出收藏` 写出来的就是这份 JSON，导入时按同一份结构读。
 *
 * 为什么是「一份 JSON 文件」而不是把 Room 表 dump 出来：
 * - 分组用**名字**引用，不用 id。换手机、重装以后分组 id 会重新生成，用 id 引用导进去全对不上。
 * - 车 / 路线 / 站各存自己的完整对象，靠各自的 id 去重，所以「导入」可以只补新的、不动已有的。
 *
 * 文件是给人看的，也是给未来的自己读的：字段名直白、带 [schema] 版本号；
 * 以后加字段时老版本读到不认识的键会忽略，不会整份解析失败。
 */
@Serializable
data class FavoritesArchive(
    val schema: Int = SCHEMA,
    /** 导出方，方便用户分清是哪个 App 导的；导入时不校验 */
    val app: String = "Trackr",
    /** 导出时刻（墙钟毫秒），只用来在文件里留个时间，导入不用 */
    val exportedAtMillis: Long = 0L,
    val groups: List<ArchivedGroup> = emptyList(),
    val items: List<ArchivedItem> = emptyList()
) {
    companion object {
        /** 当前能写、也能读的最高版本 */
        const val SCHEMA = 1
    }
}

/** 分组：只存名字和颜色；id 在导入时按名字重新对 */
@Serializable
data class ArchivedGroup(
    val name: String,
    /** [GroupColor.key]：色板名（`BLUE`）或 `#RRGGBB`；null = 不设颜色 */
    val color: String? = null
)

/**
 * 一条收藏。三种类型共用一个壳，用 [type] 区分，各自的对象放在对应字段里。
 *
 * @param group 所属分组的**名字**；null = 不分组。分组在文件里不存在时按不分组导入。
 */
@Serializable
data class ArchivedItem(
    /** `line`（线路 + 候车站）/ `route`（路线）/ `station`（整站） */
    val type: String,
    val group: String? = null,
    val line: FavoriteStationLine? = null,
    val route: TransitGroup? = null,
    val station: FavoriteStation? = null
) {
    companion object {
        const val TYPE_LINE = "line"
        const val TYPE_ROUTE = "route"
        const val TYPE_STATION = "station"
    }
}
