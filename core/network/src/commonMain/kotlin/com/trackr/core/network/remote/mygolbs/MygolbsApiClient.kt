package com.trackr.core.network.remote.mygolbs

import com.trackr.core.domain.arrival.ArrivalRules
import com.trackr.core.domain.arrival.StopOrderResolver
import com.trackr.core.domain.math.GeoDatum
import com.trackr.core.domain.math.RouteProjectionMath
import com.trackr.core.domain.platform.MonotonicClock
import com.trackr.core.domain.platform.ProcessMonotonicClock
import com.trackr.core.model.BusLineDetail
import com.trackr.core.model.BusLineDirection
import com.trackr.core.model.BusLineSummary
import com.trackr.core.model.BusStop
import com.trackr.core.model.DataSourceType
import com.trackr.core.model.LineOperatingState
import com.trackr.core.model.LineTimetable
import com.trackr.core.model.LiveBus
import com.trackr.core.model.NearbyStop
import com.trackr.core.model.NearbyStopLineStatus
import com.trackr.core.model.TimetableSegment
import com.trackr.core.network.json.JSONArray
import com.trackr.core.network.json.JSONObject
import com.trackr.core.network.remote.common.BaseTransitApiClient
import com.trackr.core.network.remote.common.NearbyLocationGate
import com.trackr.core.network.remote.common.ServiceHours
import com.trackr.core.network.remote.common.SingleFlightCache
import com.trackr.core.network.remote.common.TimetableRules
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.formUrlEncode
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt
import kotlin.time.Clock

/**
 * 掌上公交（Mygolbs）全国实时公交直连 API 客户端
 * 基于 H5 数据面协议实现，严格携带 Origin 与 Referer 头，支持纯本地直连
 */
class MygolbsApiClient(
    httpClient: HttpClient,
    /** 单调时钟：各级短缓存和逆地理复用窗口；测试可注入 */
    private val clock: MonotonicClock = ProcessMonotonicClock,
    /** 墙钟：线路详情的更新时刻；测试可注入 */
    private val wallClock: Clock = Clock.System,
    /** 附近站出网坐标的收敛策略（issue #71），和另外两个客户端共用同一个实例 */
    nearbyLocationGate: NearbyLocationGate? = null
) : BaseTransitApiClient(httpClient, nearbyLocationGate) {

    /**
     * 掌上公交返回的 `station_lat` / `station_lon` / `lat` / `lon` / `bus_lat` / `bus_lng`
     * **全部是 GCJ-02**，而入参 `LAT` / `LNG` / `MYLAT` / `MYLNG` 也按 GCJ-02 解释。
     *
     * 实测（玉林三地标与 OSM WGS-84 对比）：当 WGS-84 用时偏差 574 / 681 / 994 米；
     * 当 GCJ-02 用时偏差 176 / 145 / 444 米。之前零转换直接透传，是「掌上公交定位
     * 误差很大」的根因。
     */
    override val stationDatum: GeoDatum = GeoDatum.GCJ02

    companion object {
        const val API_URL = "https://h5.mygolbs.com/ApiData.do"
        const val ORIGIN = "https://h5.mygolbs.com"
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        private val PRICE_REGEX = Regex("""票价[:：]\s*([^\s，,]+)""")

        /** CMD=103 站表 / 首末班 / 票价等静态数据缓存时长 */
        const val ROUTE_STATIC_TTL_MS = 12 * 60 * 60 * 1000L

        /** 附近站 CMD=105 短缓存时长 */
        const val NEARBY_STOP_LINES_TTL_MS = 20_000L

        /** 搜索降级 CMD=102 结果共享时长 */
        const val SEARCH_FALLBACK_TTL_MS = 10_000L

        /** 逆地理结果（含 null）复用时长 */
        const val REVERSE_GEOCODE_TTL_MS = 30_000L

        /** 附近站 CMD=105 并发上限 */
        const val MAX_CONCURRENT_STOP_LINES = 4

        /** 发车时刻表 CMD=207 短缓存：同一线路方向 30 秒内复用 */
        const val TIMETABLE_TTL_MS = 30_000L

        /**
         * 同一个物理站台在 CMD=103 站表里的坐标偏差上限（单链聚类半径）。
         *
         * 实测同一条线不同方向给同一个站台的坐标**完全一致**（同一个坐标能重复出现十几次），
         * 所以这里只需要容忍几米的抖动，绝不能取大 —— 对向站台可以贴得很近：
         * 厦门「火车站（BRT）」11.5 米、「鸿山公园·元翔站点」15.6 米、「曾山站」17.3 米，
         * 「石亭路口站」50.9 米。取 25 / 60 米都会把这些并成一个站台，
         * 首页不写「N 个同名站台」、站点页也没有「换向」。
         */
        const val PLATFORM_CLUSTER_RADIUS_METERS = 8.0

        /**
         * 判断「这条线停在这个站台」时的并列误差。
         *
         * 现在按「离哪个站台最近就归哪个」判，不再用固定半径：两个站台只隔 50 米时，
         * 任何固定半径（以前是 120 米）都会把两侧的线都算给两边，拆出来的两个站台内容一模一样，
         * 点了「换向」看着没反应。
         */
        const val PLATFORM_MATCH_TOLERANCE_METERS = 8.0

        /**
         * 探测站台坐标时最多看几条线的上下行（每条线两次 CMD=103，都是线路详情共用的 12 小时缓存）。
         *
         * 一个站名底下可能有 3 个站台（厦门「火车站南广场站」：下行 1 个 + 上行 2 个，
         * 上行那两个相距 34.7 米），只采 4 条线会漏掉第三个。
         */
        const val PLATFORM_PROBE_LINES = 6

        /**
         * 聚不出第二个站台、或站台数还在增加时，一次再加采样几条线。
         *
         * 首页只采 2 条线起步（首屏不能被站表拖慢）；但这 2 条恰好都只走一个方向时
         * （厦门「市政府站」抽到的 955 路快线、842 路都只有下行）会误判成单站台。
         * 采样到的站台数不再变化就收工，所以单站台 / 双站台都只多花一轮。
         */
        const val PLATFORM_PROBE_STEP_LINES = 2

        /**
         * 首页附近站探站台数时只采样几条线。
         * 结果进 12 小时站表缓存，探过一次之后不再发请求；采样多了首屏会明显变慢。
         */
        const val NEARBY_PLATFORM_PROBE_LINES = 2

        /** 附近站到站预测 CMD=104 的短缓存：首页 5 秒一轮轮询，不能每轮都按线重打 */
        const val STOP_ETA_TTL_MS = 45_000L

        /**
         * 一轮附近站刷新**先等**多少条线的到站预测（按「站近、车近」优先，各站轮流取）。
         * 首屏不能等上百个请求，剩下的交给 [warmStopEtas] 在后台补，下一轮轮询就能命中缓存。
         */
        const val STOP_ETA_BUDGET = 40

        /** 后台预热时最多补多少条线（含已经等过的那批）；超出预算的线继续显示状态文字 */
        const val STOP_ETA_WARM_BUDGET = 180

        /** 站点详情页只有一个站，线路有限，一次全补齐，用户点进来就能看到分钟数 */
        const val STOP_DETAIL_ETA_BUDGET = 60

        /** 附近站 / 站点页 CMD=104 并发上限 */
        const val MAX_CONCURRENT_STOP_ETAS = 6

        /** 上一份到站预测的保留时长：比 [STOP_ETA_TTL_MS] 长，用来兜住「这一轮没补到」的线 */
        const val STOP_ETA_LAST_TTL_MS = 3 * 60_000L

        /** 站台坐标探测结果缓存时长。站台位置基本不动，首页和站点页共用同一份：
         * 首页探过之后，点进详情页就不用再按线查站表（实测一次要 6~8 个 CMD=103）。 */
        const val PLATFORM_COORDS_TTL_MS = 30 * 60_000L

        /** 首页算好的附近站留给详情页「秒开」用的时长；首页 5 秒一轮，15 秒足够新 */
        const val RECENT_NEARBY_TTL_MS = 15_000L

        /** [busAwayRank] 里看不出远近的状态文字 */
        private const val BUS_RANK_UNKNOWN = 99

        private val STOPS_AWAY_TEXT = Regex("""(\d+)\s*站""")

        /** 掌上公交的方向码：1 = 上行，2 = 下行 */
        private val UP_DOWN_CODES = listOf("1", "2")

        private val BEIJING = TimeZone.of("Asia/Shanghai")

        /** 时刻表拿不到时的固定说法（和改造前一致，避免 UI 文案漂移） */
        const val TIMETABLE_FALLBACK = "该线路暂不提供首站预测时刻表，请参考运营首末班"
        const val TIMETABLE_HISTORY_DESC = "本时刻表数据根据历史数据计算得出，仅供参考"
        const val TIMETABLE_PLANNED_DESC = "本时刻表为计划发车时间，可能临时调整，仅供参考"

        private val DEFAULT_CITIES = mapOf(
            "北京市" to "110000",
            "上海市" to "310000",
            "广州市" to "440100",
            "深圳市" to "440300",
            "成都市" to "510100",
            "重庆市" to "500000",
            "武汉市" to "420100",
            "南京市" to "320100",
            "福州市" to "350100",
            "贵阳市" to "520100",
            "玉林市" to "450900",
            "北流市" to "450981",
            "南宁市" to "450100",
            "柳州市" to "450200",
            "桂林市" to "450300"
        )

        /**
         * 将任意城市名规范化为掌上公交接收的带行政区划名称（如“福州” -> “福州市”）
         */
        fun normalizeCityName(cityName: String, knownCityNames: Set<String> = DEFAULT_CITIES.keys): String {
            val trimmed = cityName.trim()
            if (trimmed.isEmpty()) return ""
            if (knownCityNames.contains(trimmed)) return trimmed
            val withShi = if (!trimmed.endsWith("市") && !trimmed.endsWith("县") && !trimmed.endsWith("区")) "${trimmed}市" else trimmed
            if (knownCityNames.contains(withShi)) return withShi
            val found = knownCityNames.firstOrNull { it.startsWith(trimmed) || trimmed.startsWith(it.removeSuffix("市")) }
            if (found != null) return found
            return withShi
        }
    }

    private val cityNamesLock = SynchronizedObject()

    /** CMD=101 拉到的城市名（含内置兜底），受 [cityNamesLock] 保护 */
    private val cachedCityNames = HashSet<String>(DEFAULT_CITIES.keys)

    private fun addCityName(name: String) {
        synchronized(cityNamesLock) { cachedCityNames.add(name) }
    }

    fun normalizeCityName(cityName: String): String {
        val snapshot = synchronized(cityNamesLock) { cachedCityNames.toSet() }
        return normalizeCityName(cityName, snapshot)
    }

    /**
     * CMD=103 解析出的线路静态信息
     */
    private data class RouteStatic(
        val routeId: String,
        val price: String,
        val firstTime: String,
        val lastTime: String,
        val stops: List<BusStop>
    )

    /** CMD=207 解析出的原始时刻表；nextDeparture 在每次调用时按参考时间重算，所以只缓存原料 */
    private data class TimetableRaw(
        val departures: List<String>,
        val segments: List<TimetableSegment>,
        val nextTime: String?,
        val special: String
    )

    /** CMD=103 静态数据缓存（12 小时），轮询时只调 CMD=104 */
    private val routeStaticCache = SingleFlightCache<String, RouteStatic>(
        ttlMillis = ROUTE_STATIC_TTL_MS,
        maxEntries = 128,
        clock = clock
    )

    /** CMD=207 发车时刻表短缓存（30 秒），避免时刻表弹层和「没车回落」各打一次 */
    private val timetableCache = SingleFlightCache<String, TimetableRaw>(
        ttlMillis = TIMETABLE_TTL_MS,
        maxEntries = 64,
        clock = clock
    )

    /** 附近站 CMD=105 短缓存（只用于附近站，站点详情页仍每轮实时查询） */
    private val nearbyStopLinesCache = SingleFlightCache<String, NearbyStop>(
        ttlMillis = NEARBY_STOP_LINES_TTL_MS,
        maxEntries = 64,
        clock = clock
    )
    private val stopLinesSemaphore = Semaphore(MAX_CONCURRENT_STOP_LINES)

    /** 附近站到站预测短缓存（CMD=104）：key = 城市|线路|方向|站序 */
    private val stopEtaCache = SingleFlightCache<String, List<LiveBus>>(
        ttlMillis = STOP_ETA_TTL_MS,
        maxEntries = 256,
        clock = clock
    )
    private val stopEtaSemaphore = Semaphore(MAX_CONCURRENT_STOP_ETAS)

    /**
     * 上一份能用的到站预测（key 同上，TTL 更长）。
     *
     * [stopEtaCache] 只有 45 秒：过期那一轮里，没排进「先等」名额的线会退回状态文字，
     * 界面就在「10 分钟」和「6站」之间来回跳。这里留一份 3 分钟的副本，
     * 这一轮没补到的线继续显示上次的分钟数；真拿到「没有车」时才清掉，不会把开走的车一直挂着。
     */
    private val lastEtaCache = SingleFlightCache<String, List<LiveBus>>(
        ttlMillis = STOP_ETA_LAST_TTL_MS,
        maxEntries = 512,
        clock = clock
    )

    /** 站点详情核对站序时补查 CMD=103 的并发上限 */
    private val routeStaticSemaphore = Semaphore(MAX_CONCURRENT_STOP_LINES)

    /**
     * 站台坐标探测结果：key = 城市|站名。
     * 首页算「N 个同名站台」和站点页拆站台用的是同一份结果，探过一次两边都不用再查站表。
     */
    private val platformCoordsCache = SingleFlightCache<String, PlatformProbe>(
        ttlMillis = PLATFORM_COORDS_TTL_MS,
        maxEntries = 128,
        clock = clock
    )

    /** 后台预热到站预测用的作用域：不跟着某一次刷新取消，请求本身仍受 [stopEtaSemaphore] 限流 */
    private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var warmJob: Job? = null

    /**
     * 首页刚算好的附近站（含线路、分钟数、站台数），key = 城市|站名。
     *
     * 用户点进详情页时，这份数据就是他刚才在首页看到的那一份：先直接给它，
     * 页面不用先转圈几秒再「啪」地把列表弹出来（那一帧最容易掉帧）。
     * 一次性使用——读完就删，下一次轮询（站点页 3 秒一轮）走真正的请求。
     */
    private val recentNearbyCache = SingleFlightCache<String, List<NearbyStop>>(
        ttlMillis = RECENT_NEARBY_TTL_MS,
        maxEntries = 64,
        clock = clock
    )

    /** CMD=114 / CMD=110 失败时共用的 CMD=102 降级结果 */
    private val searchFallbackCache = SingleFlightCache<String, JSONObject>(
        ttlMillis = SEARCH_FALLBACK_TTL_MS,
        maxEntries = 16,
        clock = clock
    )

    private data class ReverseGeocodeCacheEntry(
        val lat: Double,
        val lng: Double,
        val atMillis: Long,
        val cityName: String?
    )

    @Volatile
    private var lastReverseGeocode: ReverseGeocodeCacheEntry? = null

    private suspend fun callApi(params: Map<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val json = executeJson {
            method = HttpMethod.Post
            url(API_URL)
            header("Origin", ORIGIN)
            header("Referer", "$ORIGIN/")
            header("User-Agent", USER_AGENT)
            // 表单体；Content-Type 由 TextContent 给出，和原来一样不带 charset
            setBody(TextContent(params.toList().formUrlEncode(), ContentType.Application.FormUrlEncoded))
        }
        val status = json.opt("status")?.toString()?.trim('"')
        if (status != "1") {
            val msg = json.optString("msg")
            throw IOException("Mygolbs upstream error status=$status msg=$msg")
        }
        json
    }

    /**
     * 查询掌上公交支持的城市列表（CMD=101，返回 城市名 -> citycode 映射）
     */
    suspend fun getCities(): Map<String, String> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, String>(DEFAULT_CITIES)
        try {
            val json = callApi(mapOf("CMD" to "101"))
            val dataArr = json.optJSONArray("data") ?: json.optJSONArray("list")
            if (dataArr != null) {
                for (i in 0 until dataArr.length()) {
                    val item = dataArr.optJSONObject(i) ?: continue
                    val name = item.optString("cityname")
                        .ifBlank { item.optString("cityName") }
                        .ifBlank { item.optString("CITYNAME") }
                    val code = item.optString("cityCode")
                        .ifBlank { item.optString("CITYCODE") }
                        .ifBlank { item.optString("code") }
                        .ifBlank { "0" }
                    if (name.isNotBlank()) {
                        result[name] = code
                        addCityName(name)
                    }
                }
            }
        } catch (_: Exception) {
            // 异常时沿用内置兜底映射
        }
        result
    }

    /**
     * CMD=102 综合搜索降级：线路搜索与站点搜索同时失败时共享同一次请求结果
     */
    private suspend fun searchFallback(normalizedCity: String, keyword: String): JSONObject {
        return searchFallbackCache.get("$normalizedCity|$keyword") {
            callApi(
                mapOf(
                    "CMD" to "102",
                    "CITYNAME" to normalizedCity,
                    "KEYWORD" to keyword,
                    "CITYKEY" to ""
                )
            )
        }
    }

    /**
     * 按关键字搜索线路（CMD=114 / CMD=102）
     * 为每条匹配线路生成正向与反向两个方向（lineId 为 mg:${cityCode}:${cityName}:${lineName}:1 与 :2）
     */
    suspend fun searchLines(cityCode: String = "", cityName: String, keyword: String): List<BusLineSummary> = withContext(Dispatchers.IO) {
        val normalizedCity = normalizeCityName(cityName)
        val results = ArrayList<BusLineSummary>()
        try {
            val json = try {
                callApi(
                    mapOf(
                        "CMD" to "114",
                        "CITYNAME" to normalizedCity,
                        "KEYWORD" to keyword,
                        "CITYKEY" to ""
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                searchFallback(normalizedCity, keyword)
            }

            val dataArr = json.optJSONArray("buslines")
                ?: json.optJSONArray("data")
                ?: json.optJSONArray("list")
                ?: JSONArray()
            val lineMap = LinkedHashMap<String, MutableList<BusLineDirection>>()
            val routeBeanByLine = LinkedHashMap<String, JSONObject>()
            for (i in 0 until dataArr.length()) {
                val item = dataArr.optJSONObject(i) ?: continue
                val lineName = item.optString("lineName").ifBlank { item.optString("LINENAME") }
                if (lineName.isBlank()) continue

                val upperOrDown = item.optString("upperOrDown").ifBlank { "1" }
                val startStation = item.optString("from")
                    .ifBlank { item.optString("startStation") }
                    .ifBlank { item.optString("firstStation") }
                val endStation = item.optString("to")
                    .ifBlank { item.optString("endStation") }
                    .ifBlank { item.optString("lastStation") }
                val price = item.optString("comments")
                val routeBean = item.optJSONObject("routeBean")
                val isSubway = routeBean?.optString("routeType") == "3" || lineName.contains("地铁")
                if (isSubway) continue // 过滤纯地铁线路
                if (routeBean != null) routeBeanByLine[lineName] = routeBean

                // 首末班按方向取：上行用 seutimes，下行用 sedtimes；以前一律写 su/eu，反向会显示错的方向时段
                val windows = serviceWindows(routeBean, upperOrDown)
                val firstTime = windows.firstOrNull()?.first
                    ?: routeBean?.optString(if (upperOrDown == "1") "suTime" else "sdTime").orEmpty()
                val lastTime = windows.lastOrNull()?.last
                    ?: routeBean?.optString(if (upperOrDown == "1") "euTime" else "edTime").orEmpty()
                val dirInt = if (upperOrDown == "1") 0 else 1

                val dir = BusLineDirection(
                    lineId = "mg:$cityCode:$normalizedCity:$lineName:$upperOrDown",
                    name = lineName,
                    lineNo = lineName,
                    direction = dirInt,
                    startStop = startStation,
                    endStop = endStation,
                    firstTime = firstTime,
                    lastTime = lastTime,
                    price = price,
                    source = DataSourceType.MYGOLBS,
                    mygolbsCityCode = cityCode,
                    mygolbsCityName = normalizedCity
                )

                lineMap.getOrPut(lineName) { mutableListOf() }.add(dir)
            }

            for ((lineName, dirs) in lineMap) {
                val effectiveDirs = if (dirs.size == 1) {
                    val d1 = dirs[0]
                    val revUpperOrDown = if (d1.direction == 0) "2" else "1"
                    // 反向的首末班从同一 routeBean 的另一方向数组取，别直接抄正向
                    val revWindows = serviceWindows(routeBeanByLine[lineName], revUpperOrDown)
                    val revDir = BusLineDirection(
                        lineId = "mg:$cityCode:$normalizedCity:$lineName:$revUpperOrDown",
                        name = lineName,
                        lineNo = lineName,
                        direction = if (d1.direction == 0) 1 else 0,
                        startStop = d1.endStop,
                        endStop = d1.startStop,
                        firstTime = revWindows.firstOrNull()?.first ?: d1.firstTime,
                        lastTime = revWindows.lastOrNull()?.last ?: d1.lastTime,
                        price = d1.price,
                        source = DataSourceType.MYGOLBS,
                        mygolbsCityCode = cityCode,
                        mygolbsCityName = normalizedCity
                    )
                    listOf(d1, revDir)
                } else {
                    dirs.sortedBy { it.direction }
                }

                results.add(
                    BusLineSummary(
                        name = lineName,
                        lineNo = lineName,
                        isSubway = false,
                        directions = effectiveDirs,
                        source = DataSourceType.MYGOLBS
                    )
                )
            }
        } catch (_: Exception) {
            // 搜索失败返回空列表
        }
        results
    }

    /**
     * 按关键字搜索公交站点（CMD=110 / CMD=102）
     */
    suspend fun searchStops(cityName: String, keyword: String): List<NearbyStop> = withContext(Dispatchers.IO) {
        val normalizedCity = normalizeCityName(cityName)
        val results = ArrayList<NearbyStop>()
        try {
            val json = try {
                callApi(
                    mapOf(
                        "CMD" to "110",
                        "CITYNAME" to normalizedCity,
                        "KEYWORD" to keyword,
                        "CITYKEY" to ""
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                searchFallback(normalizedCity, keyword)
            }

            val dataArr = json.optJSONArray("busstations") ?: JSONArray()
            val seenStops = HashSet<String>()
            for (i in 0 until dataArr.length()) {
                val item = dataArr.optJSONObject(i) ?: continue
                val stationName = item.optString("stationName").trim()
                if (stationName.isBlank() || !seenStops.add(stationName)) continue
                if (isSubwayStationName(stationName)) continue // 过滤纯地铁站（保留名称以地铁口命名的地面公交站）

                val (lat, lng) = inboundLatLng(
                    item.optDouble("station_lat", 0.0),
                    item.optDouble("station_lon", 0.0)
                )
                val stopId = "mg:$normalizedCity:$stationName"

                results.add(
                    NearbyStop(
                        stopId = stopId,
                        name = stationName,
                        wgsLat = lat,
                        wgsLng = lng,
                        physicalStId = stopId,
                        namesakeStId = stopId,
                        source = DataSourceType.MYGOLBS
                    )
                )
            }
        } catch (_: Exception) {
            // 搜索失败返回空列表
        }
        results
    }

    /**
     * 根据站点名获取停靠该站点的所有线路及实时状态（CMD=105），**按站名合并、不区分站台**。
     *
     * 站点详情页要用 [getStopPlatforms]（会把马路两侧的物理站台分开）；
     * 这个不带站台拆分、也不带坐标，方向由上游随便挑一侧，只适合不关心站台的场景。
     */
    suspend fun getStopLines(cityName: String, stationName: String): NearbyStop = withContext(Dispatchers.IO) {
        val normalizedCity = normalizeCityName(cityName)
        val cleanStation = stationName.trim()
        try {
            // 站点详情页是开始追踪 / 一起等的入口：站序必须按站表核对过（issue #41）
            fetchStopLines(normalizedCity, cleanStation, verifyOrders = true)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyStopLines(normalizedCity, cleanStation)
        }
    }

    private fun emptyStopLines(normalizedCity: String, cleanStation: String): NearbyStop {
        val stopId = MygolbsIds.stopId(normalizedCity, cleanStation)
        return NearbyStop(
            stopId = stopId,
            name = cleanStation,
            physicalStId = stopId,
            namesakeStId = stopId,
            source = DataSourceType.MYGOLBS
        )
    }

    /** 一个物理站台的位置（CMD=103 站表里同名站聚出来的坐标中心） */
    private data class PlatformCoord(val lat: Double, val lng: Double)

    /**
     * 站点详情用：按**物理站台**拆开同名站点，返回每个站台自己的线路。
     *
     * 掌上公交只有站名、没有站台 id，但它并不是拿不到反向站台：
     * - CMD=103 站表里每个站都带坐标，同一条线的上行和下行在「岳阳小区站」这种对向站台
     *   给出的坐标是**两个不同的点**（实测厦门相差 150 米左右），按坐标聚类就能把站台分出来；
     * - CMD=105 的 `upperOrDown` 是「相对我所在位置」的方向，把站台坐标当 MYLAT/MYLNG 传进去，
     *   上游就会按那个站台给方向。不传时它随便挑一侧，方向可能是反的。
     *
     * 所以这里先探坐标、再按站台重新各查一次。**聚不出第二个站台就老老实实返回一个**——
     * 像厦门「新店山前站」4 条线（790/751/722 上行 + 738 下行）本来就只有一个站台，
     * 以前按 `upperOrDown` 分组把它拆成 3+1，是错的。
     */
    suspend fun getStopPlatforms(cityName: String, stationName: String): List<NearbyStop> = withContext(Dispatchers.IO) {
        val normalizedCity = normalizeCityName(cityName)
        val cleanStation = stationName.trim()
        if (cleanStation.isBlank()) return@withContext emptyList()

        // 首页刚刷过这个站：直接把那一份给出去（含分钟数），页面第一帧就有内容。
        // 只用一次——站点页 3 秒轮询一次，下一轮就走真正的请求，核对站序 / 拆站台都不耽误。
        val recentKey = "$normalizedCity|$cleanStation"
        val recent = recentNearbyCache.getCached(recentKey)
        if (recent != null && recent.all { it.platformCount <= 1 }) {
            recentNearbyCache.invalidate(recentKey)
            return@withContext recent
        }

        // 要真的查了：先让出后台预热，详情页的请求优先（预热是首页的事，可以等下一轮）
        warmJob?.cancel()
        warmJob = null

        val base = try {
            fetchStopLines(normalizedCity, cleanStation, verifyOrders = true)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyStopLines(normalizedCity, cleanStation)
        }
        if (base.lines.isEmpty()) return@withContext listOf(base)

        val platforms = discoverPlatformCoords(normalizedCity, cleanStation, base)
        if (platforms.size < 2) {
            val coord = platforms.firstOrNull()
            val single = if (coord == null) base else base.copy(wgsLat = coord.lat, wgsLng = coord.lng)
            return@withContext enrichStopEtasSafely(normalizedCity, listOf(single), budget = STOP_DETAIL_ETA_BUDGET)
        }

        val perPlatform = platforms.mapIndexedNotNull { index, coord ->
            val stop = try {
                fetchStopLines(
                    normalizedCity = normalizedCity,
                    cleanStation = cleanStation,
                    verifyOrders = true,
                    myLat = coord.lat,
                    myLng = coord.lng
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            } ?: return@mapIndexedNotNull null

            // 上游的线路集合是整站并集，会带上只停对向站台的车：按站表坐标剔掉
            val kept = stop.lines.filter { lineBelongsHere(it, normalizedCity, cleanStation, coord, platforms) }
            if (kept.isEmpty()) return@mapIndexedNotNull null
            stop.copy(
                physicalStId = MygolbsIds.platformId(normalizedCity, cleanStation, index + 1),
                wgsLat = coord.lat,
                wgsLng = coord.lng,
                lines = kept,
                platformCount = platforms.size
            )
        }

        // 拆完只剩一个站台（另一个查失败 / 线路全被剔掉）：退回单站台，别让「换向」点了没变化
        if (perPlatform.size < 2) {
            return@withContext enrichStopEtasSafely(
                normalizedCity,
                listOf(base.copy(platformCount = 1)),
                budget = STOP_DETAIL_ETA_BUDGET
            )
        }
        enrichStopEtasSafely(normalizedCity, perPlatform, budget = STOP_DETAIL_ETA_BUDGET * perPlatform.size)
    }

    /** 补到站预测失败不影响主数据：站点页照样要能把线路列出来 */
    private suspend fun enrichStopEtasSafely(
        normalizedCity: String,
        stops: List<NearbyStop>,
        budget: Int = STOP_ETA_BUDGET,
        warmRest: Boolean = false
    ): List<NearbyStop> = try {
        enrichStopEtas(normalizedCity, stops, budget, warmRest)
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        stops
    }

    /**
     * 探出这个站名下的物理站台坐标：拿前几条线的上下行去 CMD=103 站表里找同名站的坐标，再按距离聚类。
     * 站表走 [routeStaticCache]（12 小时，和线路详情共用），正常情况不会再打网络。
     *
     * 结果进 [platformCoordsCache]：首页算「N 个同名站台」和站点页拆站台共用同一份。
     *
     * @param probeLines 至少要采样几条线：首页 2 条起步（首屏不能被站表拖慢），站点页 4 条。
     *   聚不出第二个站台时会继续加采样，见 [PlatformProbe.sampledLines]。
     */
    private suspend fun discoverPlatformCoords(
        normalizedCity: String,
        cleanStation: String,
        base: NearbyStop,
        probeLines: Int = PLATFORM_PROBE_LINES
    ): List<PlatformCoord> {
        val key = "$normalizedCity|$cleanStation"
        val refs = base.lines
            .mapNotNull { MygolbsIds.parseLineId(it.line.lineId) }
            .distinctBy { it.lineName }
        val wanted = minOf(probeLines, refs.size)
        val cached = platformCoordsCache.getCached(key)
        // 已经拆出两个站台就是结论，再采也只会更细；采样条数够了也不用再探
        if (cached != null && (cached.coords.size >= 2 || cached.sampledLines >= wanted)) return cached.coords
        if (refs.isEmpty()) return cached?.coords.orEmpty()

        // 缓存里的结论不够用（首页只采了 2 条线，站点页要 4 条）：必须先作废再探。
        // 直接调 platformCoordsCache.get(key) 的话，它内部会先命中那份未过期的旧值直接返回，
        // 传进去的 loader 根本不会执行 —— 「采样数不够就补探」以前就是这样一直没生效的。
        if (cached != null) platformCoordsCache.invalidate(key)

        return platformCoordsCache.get(key) {
            var count = wanted.coerceAtLeast(1)
            val maxCount = minOf(refs.size, PLATFORM_PROBE_LINES)
            var clusters = clusterPlatformCoords(probePlatformCoords(normalizedCity, refs.take(count), cleanStation))
            // 站台数还在涨就继续加采样，直到不再变化：
            // - 采到的线恰好都只走一个方向（市政府站抽到的 955 路快线、842 路都只有下行）→ 0 → 1
            // - 还有第三个站台没露面（火车站南广场站）→ 2 → 3
            // 判据是**聚出来的站台数**，不是采到的坐标条数——同侧几条线的坐标会落在同一个簇里。
            while (count < maxCount) {
                val next = minOf(maxCount, count + PLATFORM_PROBE_STEP_LINES)
                val grown = clusterPlatformCoords(probePlatformCoords(normalizedCity, refs.take(next), cleanStation))
                val grew = grown.size > clusters.size
                clusters = grown
                count = next
                if (!grew) break
            }
            PlatformProbe(sampledLines = count, coords = clusters)
        }.coords
    }

    /** 这些线各方向的站表坐标，并行查（串行时一个站要 6~8 次往返，点进详情页会明显卡一下） */
    private suspend fun probePlatformCoords(
        normalizedCity: String,
        refs: List<MygolbsIds.LineRef>,
        cleanStation: String
    ): List<PlatformCoord> = coroutineScope {
        refs.flatMap { ref ->
            UP_DOWN_CODES.map { direction ->
                async { stationCoordOf(normalizedCity, ref, direction, cleanStation) }
            }
        }.awaitAll().filterNotNull()
    }

    /** 站台坐标探测结果；[sampledLines] 是这次真正采样了几条线，采样更多的结果更可信 */
    private data class PlatformProbe(val sampledLines: Int, val coords: List<PlatformCoord>)

    /** 这条线这个方向的站表里，[cleanStation] 那一站的坐标 */
    private suspend fun stationCoordOf(
        normalizedCity: String,
        ref: MygolbsIds.LineRef,
        direction: String,
        cleanStation: String
    ): PlatformCoord? {
        val stops = routeStaticStops(ref, normalizedCity, direction) ?: return null
        val order = StopOrderResolver.resolve(stops, 0, cleanStation) ?: return null
        val stop = stops.firstOrNull { it.order == order } ?: return null
        return if (stop.wgsLat > 0.0 && stop.wgsLng > 0.0) PlatformCoord(stop.wgsLat, stop.wgsLng) else null
    }

    /** CMD=103 站表：先看缓存，没有才现查（受 [routeStaticSemaphore] 限流） */
    private suspend fun routeStaticStops(
        ref: MygolbsIds.LineRef,
        normalizedCity: String,
        direction: String
    ): List<BusStop>? {
        val key = routeStaticKey(ref.cityCode, normalizedCity, ref.lineName, direction)
        routeStaticCache.getCached(key)?.stops?.let { return it }
        return try {
            routeStaticSemaphore.withPermit {
                loadRouteStatic(ref.cityCode, normalizedCity, ref.lineName, direction)
            }.stops
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    /** 把坐标按距离聚类（单链聚类），返回每个簇的中心；顺序按纬度、经度排，保证站台编号稳定 */
    private fun clusterPlatformCoords(coords: List<PlatformCoord>): List<PlatformCoord> {
        if (coords.isEmpty()) return emptyList()
        val clusters = ArrayList<MutableList<PlatformCoord>>()
        for (coord in coords) {
            val hit = clusters.firstOrNull { cluster ->
                cluster.any { distanceBetween(it, coord) < PLATFORM_CLUSTER_RADIUS_METERS }
            }
            if (hit != null) hit.add(coord) else clusters.add(mutableListOf(coord))
        }
        return clusters
            .map { cluster ->
                PlatformCoord(
                    lat = cluster.sumOf { it.lat } / cluster.size,
                    lng = cluster.sumOf { it.lng } / cluster.size
                )
            }
            .sortedWith(compareBy({ it.lat }, { it.lng }))
    }

    /**
     * 这条线这个方向是不是真的停在这个站台上；站表里查不到就不下结论（保留）。
     *
     * 按「离哪个站台最近就归哪个」判，不用固定半径：对向站台的距离从 50 米（石亭路口站）
     * 到 200 米（七星路口站）都有，任何固定半径不是漏判就是误判。
     */
    private suspend fun lineBelongsHere(
        status: NearbyStopLineStatus,
        normalizedCity: String,
        cleanStation: String,
        coord: PlatformCoord,
        allCoords: List<PlatformCoord>
    ): Boolean {
        val ref = MygolbsIds.parseLineId(status.line.lineId) ?: return true
        val own = stationCoordOf(normalizedCity, ref, ref.direction, cleanStation) ?: return true
        val nearest = allCoords.minOf { distanceBetween(own, it) }
        return distanceBetween(own, coord) <= nearest + PLATFORM_MATCH_TOLERANCE_METERS
    }

    private fun distanceBetween(a: PlatformCoord, b: PlatformCoord): Double =
        RouteProjectionMath.calculateDistanceMeters(a.lat, a.lng, b.lat, b.lng)?.toDouble()
            ?: Double.MAX_VALUE


    /**
     * 掌上公交的方向首末班时段：上行（1）用 `seutimes`，下行（2）用 `sedtimes`。
     * 这些字段和 CMD=103 的 `firstLast` 一致；没有时才退回 `su/eu` 或 `sd/ed`。
     */
    private fun serviceWindows(routeBean: JSONObject?, upperOrDown: String): List<ServiceHours.Window> {
        val key = if (upperOrDown == "1") "seutimes" else "sedtimes"
        val arr = routeBean?.optJSONArray(key)
        val windows = ArrayList<ServiceHours.Window>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val first = item.optString("first").trim()
                val last = item.optString("last").trim()
                if (first.isNotBlank() && last.isNotBlank()) {
                    windows.add(ServiceHours.Window(first, last))
                }
            }
        }
        if (windows.isNotEmpty()) return windows

        val fallbackFirst = routeBean
            ?.optString(if (upperOrDown == "1") "suTime" else "sdTime")
            .orEmpty()
            .trim()
        val fallbackLast = routeBean
            ?.optString(if (upperOrDown == "1") "euTime" else "edTime")
            .orEmpty()
            .trim()
        return if (fallbackFirst.isNotBlank() && fallbackLast.isNotBlank()) {
            listOf(ServiceHours.Window(fallbackFirst, fallbackLast))
        } else {
            emptyList()
        }
    }

    /**
     * 附近站专用：CMD=105 结果 20 秒内复用，并限制并发；失败时不缓存，返回空线路站点
     *
     * @param lat / @param lng 站点自己的坐标：带上它上游才会按「最近的那个站台」给方向，
     *   不带时同一路车可能显示成反向。缓存按城市+站名，坐标不会变，不影响命中率。
     */
    private suspend fun getStopLinesForNearby(
        normalizedCity: String,
        stationName: String,
        lat: Double,
        lng: Double
    ): NearbyStop {
        val cleanStation = stationName.trim()
        return try {
            nearbyStopLinesCache.get("$normalizedCity|$cleanStation") {
                // 附近站一次查很多站，不为核对站序逐条线补查站表，只用已缓存的站表核对
                stopLinesSemaphore.withPermit {
                    fetchStopLines(
                        normalizedCity = normalizedCity,
                        cleanStation = cleanStation,
                        verifyOrders = false,
                        myLat = lat,
                        myLng = lng
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyStopLines(normalizedCity, cleanStation)
        }
    }

    /**
     * CMD=105 请求与解析；网络或上游错误直接抛出，由调用方决定兜底
     *
     * @param myLat / @param myLng 查询时「我」所在的坐标。**决定返回哪一侧站台**：
     *   不传时上游随便挑一侧，同一条线拿到的 `upperOrDown` 可能正好是反向的；
     *   传了就会按离这个坐标最近的那个物理站台给方向。站台页「换向」靠的就是这个。
     */
    private suspend fun fetchStopLines(
        normalizedCity: String,
        cleanStation: String,
        verifyOrders: Boolean,
        myLat: Double? = null,
        myLng: Double? = null
    ): NearbyStop {
        val stopId = MygolbsIds.stopId(normalizedCity, cleanStation)
        val nowHHMM = beijingNowHHMM()
        // 模型里的坐标是 WGS-84，上游要 GCJ-02，发出去前必须换回来（不换会偏 250 米，
        // 站台就落到马路对面去了，方向跟着反）
        val (outLat, outLng) = if (myLat != null && myLng != null && myLat > 0.0 && myLng > 0.0) {
            outboundLatLng(myLat, myLng)
        } else {
            0.0 to 0.0
        }
        val queryLat = outLat.takeIf { it > 0.0 }?.toString().orEmpty()
        val queryLng = outLng.takeIf { it > 0.0 }?.toString().orEmpty()
        val json = callApi(
            mapOf(
                "CMD" to "105",
                "CITYNAME" to normalizedCity,
                "STATIONNAME" to cleanStation,
                "LAT" to queryLat,
                "LNG" to queryLng,
                "MYLAT" to queryLat,
                "MYLNG" to queryLng,
                "CITYKEY" to ""
            )
        )

        val dataArr = json.optJSONArray("data") ?: JSONArray()
        val lineStatuses = ArrayList<NearbyStopLineStatus>()
        for (i in 0 until dataArr.length()) {
            val item = dataArr.optJSONObject(i) ?: continue
            val lineName = item.optString("lineName").ifBlank { item.optString("routeName") }
            if (lineName.isBlank()) continue

            val upperOrDown = item.optString("upperOrDown").ifBlank { "1" }
            val from = item.optString("from")
            val to = item.optString("to")
            val comments = item.optString("comments")
            val neartext = item.optString("neartext")
            val neartime = item.optString("neartime")
            // CMD=105 的 stationOrder 恒为 0；能用的站序在 stationID：它是这条线在本站的序号（0 起，站序 = stationID + 1）。
            // 莆田、厦门、泉州、玉林都对得上 CMD=103 站表里的 order。
            val stationOrder = item.optInt("stationOrder", 0).takeIf { it > 0 }
                ?: item.optString("stationID").toIntOrNull()?.takeIf { it >= 0 }?.plus(1)
                ?: 0
            val routeBean = item.optJSONObject("routeBean")
            val isSubway = routeBean?.optString("routeType") == "3" || lineName.contains("地铁")
            if (isSubway) continue // 过滤纯地铁线路

            val windows = serviceWindows(routeBean, upperOrDown)
            val firstTime = windows.firstOrNull()?.first
                ?: routeBean?.optString(if (upperOrDown == "1") "suTime" else "sdTime").orEmpty()
            val lastTime = windows.lastOrNull()?.last
                ?: routeBean?.optString(if (upperOrDown == "1") "euTime" else "edTime").orEmpty()

            val lineDir = BusLineDirection(
                lineId = "mg:0:$normalizedCity:$lineName:$upperOrDown",
                name = lineName,
                lineNo = lineName,
                direction = if (upperOrDown == "1") 0 else 1,
                startStop = from,
                endStop = to,
                firstTime = firstTime,
                lastTime = lastTime,
                price = comments,
                source = DataSourceType.MYGOLBS,
                mygolbsCityName = normalizedCity
            )

            val hasReal = routeBean?.let { rb ->
                if (rb.has("hasReal")) rb.optInt("hasReal", 1) else 1
            } ?: 1

            // 上游 neartext 形如「7站 [开往 市检察院]」「1站 [到达 祥和山庄]」：方括号里是终点或下一站，
            // 首页卡片和站点行放不下，只留「7站」「即将到站」「已到站」「等待发车」（「2站到达」这类也去掉「到达」）。
            val nearTextClean = neartext
                .substringBefore('[')
                .substringBefore('【')
                .trim()
                .removeSuffix("到达")
                .trim()
            // 上游末班之后仍回「等待发车」；用同一方向的首末班时段判断，和车来了统一成「末班已过」
            val serviceState = ServiceHours.state(nowHHMM, windows)
            val statusText = when {
                hasReal == 0 -> "未开通实时"
                nearTextClean.isNotBlank() -> {
                    if (serviceState == ServiceHours.State.AFTER_LAST &&
                        (nearTextClean == "等待发车" || nearTextClean == "正在运营中")
                    ) {
                        "末班已过"
                    } else {
                        nearTextClean
                    }
                }
                neartime.isNotBlank() -> "预计 ${neartime.trim()} 到达"
                serviceState == ServiceHours.State.AFTER_LAST -> "末班已过"
                else -> "正在运营中"
            }

            lineStatuses.add(
                NearbyStopLineStatus(
                    line = lineDir,
                    targetOrder = stationOrder,
                    targetStopId = stopId,
                    targetStopName = cleanStation,
                    statusText = statusText,
                    preArrivalTime = if (hasReal == 0) null else neartime.takeIf { it.isNotBlank() }
                )
            )
        }

        val verified = coroutineScope {
            lineStatuses.map { status ->
                async { verifyStationOrder(status, normalizedCity, cleanStation, loadIfMissing = verifyOrders) }
            }.awaitAll()
        }

        return NearbyStop(
            stopId = stopId,
            name = cleanStation,
            physicalStId = stopId,
            namesakeStId = stopId,
            lines = verified,
            source = DataSourceType.MYGOLBS
        )
    }

    /**
     * CMD=105 的站序是拿 stationID 推的（stationID + 1）。有的城市 stationID 是站点编号而不是序号，
     * 推出来的站序比全线站数还大，追踪和通知里就成了「还有 9xx 站」（issue #41）。
     * 用 CMD=103 站表按站名核对：站名对得上就用站表里的站序；对不上、推出来的站序又不在站表里时清成 0（站序未知）。
     *
     * @param loadIfMissing 站表没缓存时要不要现查（12 小时缓存，和线路详情共用）；false 时只用已缓存的站表
     */
    private suspend fun verifyStationOrder(
        status: NearbyStopLineStatus,
        normalizedCity: String,
        cleanStation: String,
        loadIfMissing: Boolean
    ): NearbyStopLineStatus {
        val ref = MygolbsIds.parseLineId(status.line.lineId) ?: return status
        val key = routeStaticKey(ref.cityCode, normalizedCity, ref.lineName, ref.direction)
        val stops = routeStaticCache.getCached(key)?.stops
            ?: if (loadIfMissing) {
                try {
                    routeStaticSemaphore.withPermit {
                        loadRouteStatic(ref.cityCode, normalizedCity, ref.lineName, ref.direction)
                    }.stops
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        if (stops.isNullOrEmpty()) return status
        val resolved = StopOrderResolver.resolve(stops, status.targetOrder, cleanStation)
            ?: status.targetOrder.takeIf { StopOrderResolver.isInRange(stops, it) }
            ?: 0
        return if (resolved == status.targetOrder) status else status.copy(targetOrder = resolved)
    }

    /**
     * 逆地理城市反查（CMD=108）：根据经纬度反查所在城市名
     */
    suspend fun reverseGeocodeCityName(wgsLat: Double, wgsLng: Double): String? {
        if (wgsLat <= 0.0 || wgsLng <= 0.0) return null
        val now = clock.elapsedMillis()
        lastReverseGeocode?.let { cached ->
            if (cached.lat == wgsLat && cached.lng == wgsLng && now - cached.atMillis in 0 until REVERSE_GEOCODE_TTL_MS) {
                return cached.cityName
            }
        }
        val result = fetchReverseGeocodeCityName(wgsLat, wgsLng)
        // null 结果也短时缓存，避免紧接着重复请求
        lastReverseGeocode = ReverseGeocodeCacheEntry(wgsLat, wgsLng, now, result)
        return result
    }

    private suspend fun fetchReverseGeocodeCityName(wgsLat: Double, wgsLng: Double): String? = withContext(Dispatchers.IO) {
        try {
            // 反查城市只需要百米级精度，没必要把精确坐标发出去
            val (queryLat, queryLng) = nearbyQueryLatLng(wgsLat, wgsLng)
            val (lat, lng) = outboundLatLng(queryLat, queryLng)
            val json = callApi(
                mapOf(
                    "CMD" to "108",
                    "LAT" to lat.toString(),
                    "LNG" to lng.toString(),
                    "MYLAT" to lat.toString(),
                    "MYLNG" to lng.toString()
                )
            )
            val cityName = json.optString("msg").trim()
            if (cityName.isNotBlank() && cityName != "error") {
                cityName
            } else null
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 探测周边公交站点（CMD=106）：根据经纬度获取附近站点列表并并发拉取实时到站
     */
    suspend fun getNearbyStops(
        cityName: String,
        wgsLat: Double,
        wgsLng: Double,
        limit: Int = 4
    ): List<NearbyStop> = withContext(Dispatchers.IO) {
        val normalizedCity = normalizeCityName(cityName)
        try {
            // 出网用收敛后的坐标（隐私门控）；下面的距离计算仍用精确的 wgsLat/wgsLng
            val (queryLat, queryLng) = nearbyQueryLatLng(wgsLat, wgsLng)
            val (outLat, outLng) = outboundLatLng(queryLat, queryLng)
            val json = callApi(
                mapOf(
                    "CMD" to "106",
                    "CITYNAME" to normalizedCity,
                    "LAT" to outLat.toString(),
                    "LNG" to outLng.toString(),
                    "MYLAT" to outLat.toString(),
                    "MYLNG" to outLng.toString()
                )
            )
            val dataArr = json.optJSONArray("data") ?: return@withContext emptyList()
            val rawStationList = ArrayList<Triple<String, Double, Double>>() // name, lat, lng
            val distMap = HashMap<String, Int>()

            for (i in 0 until dataArr.length()) {
                val item = dataArr.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isBlank()) continue
                // 过滤纯地铁站点
                if (isSubwayStationName(name)) continue

                // 上游是 GCJ-02，先换回 WGS-84 再算距离、再进模型
                val (lat, lng) = inboundLatLng(
                    item.optDouble("lat", 0.0),
                    item.optDouble("lon", 0.0)
                )
                val dis = item.optInt("dis", 0)

                rawStationList.add(Triple(name, lat, lng))
                val resolvedDist = resolveDistance(dis.takeIf { it > 0 }, wgsLat, wgsLng, lat, lng)
                if (resolvedDist != null) {
                    distMap[name] = resolvedDist
                }
                if (rawStationList.size >= limit) break
            }

            if (rawStationList.isEmpty()) {
                return@withContext emptyList()
            }

            // 并发调用 CMD=105 补齐停靠线路与实时在途数据（20 秒短缓存 + 并发上限）
            val stops = coroutineScope {
                rawStationList.map { (name, lat, lng) ->
                    async {
                        val stop = getStopLinesForNearby(normalizedCity, name, lat, lng)
                        stop.copy(
                            wgsLat = if (lat > 0.0) lat else stop.wgsLat,
                            wgsLng = if (lng > 0.0) lng else stop.wgsLng,
                            distanceMeters = distMap[name] ?: stop.distanceMeters,
                            source = DataSourceType.MYGOLBS,
                            // 首页卡片要写「2 个同名站台」，和车来了对齐
                            platformCount = nearbyPlatformCount(normalizedCity, name, stop)
                        )
                    }
                }.awaitAll()
            }

            // CMD=105 只给「2站」这种文字，预计几分钟要按线补查 CMD=104，见 enrichStopEtas。
            // 补时间失败绝不能把整页附近站拖没：失败就原样返回只有状态文字的那份。
            val enriched = enrichStopEtasSafely(normalizedCity, stops, budget = STOP_ETA_BUDGET, warmRest = true)
            // 留给详情页秒开：用户点进去看到的就是这份数据，不必再转圈等一轮请求
            enriched.forEach { stop ->
                recentNearbyCache.put("$normalizedCity|${stop.name}", listOf(stop))
            }
            enriched
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * 站点页 / 附近站卡片上的「预计几分钟 + 还有几站」。
     *
     * CMD=105 的 `neartext` 只有「2站」，分钟数在上游的 CMD=104 里（`routeOnStationRTimeInfoList`
     * 同时给 `busToStationCount` 和 `busToStationTime`）。CMD=104 是**按线**查的，一个站几十条线、
     * 首页还 5 秒轮询一轮，所以这里限三件事：短缓存、并发上限、每轮预算。
     *
     * @param budget 这一轮**先等**多少条线（等不到就只显示状态文字，绝不编数据）
     * @param warmRest 剩下的线要不要在后台补进缓存。首页开着：首屏不能被上百个请求拖住，
     *   但下一轮轮询（5 秒后）要能看到分钟数，所以把其余线路放到后台预热。
     */
    private suspend fun enrichStopEtas(
        normalizedCity: String,
        stops: List<NearbyStop>,
        budget: Int = STOP_ETA_BUDGET,
        warmRest: Boolean = false
    ): List<NearbyStop> {
        if (stops.isEmpty()) return stops

        // 候选按「站近优先、站内车近优先」排队，预算不够时先保证用户一眼看到的那几条
        val candidates = ArrayList<Triple<Int, Int, Int>>(stops.size * 4)
        stops.forEachIndexed { stopIndex, stop ->
            stop.lines.forEachIndexed { lineIndex, status ->
                if (status.line.lineId.isBlank() || status.targetOrder <= 0) return@forEachIndexed
                if (status.statusText.startsWith("未开通实时")) return@forEachIndexed
                candidates.add(Triple(stopIndex, lineIndex, busAwayRank(status.statusText)))
            }
        }
        if (candidates.isEmpty()) return stops

        val picked = pickEtasFairly(candidates, stops.size, budget)
        val fetched = fetchEtas(normalizedCity, stops, picked)

        if (warmRest && picked.size < candidates.size) {
            val pickedKeys = picked.mapTo(HashSet()) { it.first to it.second }
            warmStopEtas(normalizedCity, stops, candidates.filterNot { (s, l, _) -> (s to l) in pickedKeys })
        }

        return stops.mapIndexed { stopIndex, stop ->
            var changed = false
            val lines = stop.lines.mapIndexed { lineIndex, status ->
                val entry = fetched[stopIndex to lineIndex]
                // entry == null：这一轮没排到名额，用上一次的分钟数兜着，别让界面在「10 分钟」和「6站」之间跳
                val buses = entry ?: lastEtasOf(normalizedCity, status)
                if (buses.isEmpty()) {
                    status
                } else {
                    changed = true
                    status.copy(approachingBuses = buses)
                }
            }
            if (changed) stop.copy(lines = lines) else stop
        }
    }

    /**
     * 各站轮流取一条，直到用完预算。
     *
     * 一口气按站序排会让第一个站（可能 25 条线）把预算吃光，后面几个站一条都补不到——
     * 用户看到的就是「前几条有分钟数，后面全是 6站 7站」。
     */
    private fun pickEtasFairly(
        candidates: List<Triple<Int, Int, Int>>,
        stopCount: Int,
        budget: Int
    ): List<Triple<Int, Int, Int>> {
        if (budget <= 0) return emptyList()
        val groups = (0 until stopCount).map { index ->
            candidates.filter { it.first == index }.sortedBy { it.third }
        }
        val picked = ArrayList<Triple<Int, Int, Int>>(budget)
        var round = 0
        while (picked.size < budget && groups.any { it.size > round }) {
            for (group in groups) {
                if (picked.size >= budget) break
                group.getOrNull(round)?.let(picked::add)
            }
            round++
        }
        return picked
    }

    /** 并发补一批线的到站预测；失败的线不在结果里（调用方保留状态文字） */
    private suspend fun fetchEtas(
        normalizedCity: String,
        stops: List<NearbyStop>,
        picked: List<Triple<Int, Int, Int>>
    ): Map<Pair<Int, Int>, List<LiveBus>> {
        if (picked.isEmpty()) return emptyMap()
        return coroutineScope {
            picked.map { (stopIndex, lineIndex, _) ->
                async { (stopIndex to lineIndex) to stopEtas(normalizedCity, stops[stopIndex].lines[lineIndex]) }
            }.awaitAll()
        }.toMap()
    }

    /**
     * 后台把这一轮没等到的线补进 [stopEtaCache]。不阻塞首页首屏，下一轮轮询直接命中缓存。
     * 同一时间只跑一个预热任务，避免每 5 秒叠一层。
     */
    private fun warmStopEtas(
        normalizedCity: String,
        stops: List<NearbyStop>,
        rest: List<Triple<Int, Int, Int>>
    ) {
        if (rest.isEmpty() || warmJob?.isActive == true) return
        val limited = rest.take((STOP_ETA_WARM_BUDGET - STOP_ETA_BUDGET).coerceAtLeast(0))
        if (limited.isEmpty()) return
        warmJob = warmScope.launch {
            coroutineScope {
                limited.forEach { (stopIndex, lineIndex, _) ->
                    launch { stopEtas(normalizedCity, stops[stopIndex].lines[lineIndex]) }
                }
            }
        }
    }

    /**
     * 解析顶层 `speedlist` 成「按站序的路段速度（km/h）」。
     *
     * 上游每条是 `{"co":"green","speed":811.0}`：
     * - `speed` 单位是**米/分钟**（811 m/min ≈ 48.7 km/h）。按 km/h 直读会得到 811，
     *   比高铁还快，所以必须换算：`km/h = speed * 60 / 1000`。
     * - 数组长度 = 站数 - 1（每段从第 i 站到第 i+1 站）。
     * - `co` 是路况色（green 畅通 / 其他可能拥堵），这里只取数值，颜色留给 UI 需要时再用。
     *
     * 取不到、或数值明显不合理（<=0）时给 0，UI 侧据 `> 0` 决定不显示，
     * 而不是编一个数出来。
     */
    private fun parseSegmentSpeeds(realtimeJson: JSONObject): List<Double> {
        val arr = realtimeJson.optJSONArray("speedlist") ?: return emptyList()
        return List(arr.length()) { i ->
            val metersPerMinute = arr.optJSONObject(i)?.optDouble("speed", 0.0) ?: 0.0
            if (metersPerMinute > 0.0) metersPerMinute * 60.0 / 1000.0 else 0.0
        }
    }

    /** 「2站」/「即将到站」/「已到站」换成先后次序（越小越近），只用来决定补查的优先顺序 */
    private fun busAwayRank(statusText: String): Int {
        val text = statusText.trim()
        if (text.isEmpty()) return BUS_RANK_UNKNOWN
        if (text.startsWith("已到站") || text.startsWith("即将")) return 0
        return STOPS_AWAY_TEXT.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: BUS_RANK_UNKNOWN
    }

    /** 一条线在这个站的到站预测（CMD=104），带 45 秒短缓存 */
    private suspend fun stopEtas(
        normalizedCity: String,
        status: NearbyStopLineStatus
    ): List<LiveBus> {
        val ref = MygolbsIds.parseLineId(status.line.lineId) ?: return emptyList()
        val key = etaKey(normalizedCity, ref, status.targetOrder)
        val buses = try {
            stopEtaCache.get(key) {
                stopEtaSemaphore.withPermit { fetchStopEtas(ref, normalizedCity, status.targetOrder) }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // 请求失败不是「没有车」：沿用上一次的结果，别把分钟数抹掉
            return lastEtaCache.getCached(key).orEmpty()
        }
        // 留一份长期副本给「这一轮没排到名额」的线用；真没车了要清掉，不能一直挂着上一班
        if (buses.isEmpty()) lastEtaCache.invalidate(key) else lastEtaCache.put(key, buses)
        return buses
    }

    private fun etaKey(normalizedCity: String, ref: MygolbsIds.LineRef, targetOrder: Int): String =
        "$normalizedCity|${ref.lineName}|${ref.direction}|$targetOrder"

    /** 这一轮没补到时的兜底：上次拿到的分钟数（10 分钟内有效），没有就空 */
    private fun lastEtasOf(normalizedCity: String, status: NearbyStopLineStatus): List<LiveBus> {
        val ref = MygolbsIds.parseLineId(status.line.lineId) ?: return emptyList()
        return lastEtaCache.getCached(etaKey(normalizedCity, ref, status.targetOrder)).orEmpty()
    }

    /**
     * CMD=104 里「到本站的预测」：每条在途车一行，`busToStationCount` 还有几站、`busToStationTime` 还有几分钟。
     * 用「站序 - 还有几站」还原车辆当前位置，交给 [com.trackr.core.domain.arrival.ArrivalText] 统一算文字。
     */
    private suspend fun fetchStopEtas(
        ref: MygolbsIds.LineRef,
        cityName: String,
        targetOrder: Int
    ): List<LiveBus> {
        val json = callApi(
            mapOf(
                "CMD" to "104",
                "CITYNAME" to cityName,
                "CITYCODE" to ref.cityCode,
                "LINENAME" to ref.lineName,
                "DIRECTION" to ref.direction,
                "STATIONORDER" to targetOrder.toString(),
                "CITYKEY" to ""
            )
        )
        if (json.optInt("hasReal", 1) == 0) return emptyList()
        val arr = json.optJSONArray("routeOnStationRTimeInfoList") ?: return emptyList()
        val buses = ArrayList<LiveBus>(arr.length())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val stopsAway = e.optInt("busToStationCount", -1)
            if (stopsAway < 0) continue
            val minutes = e.optDouble("busToStationTime", -1.0)
            // busToStationTime = 0 不是「没有预测」，是「小于 1 分钟」（busToStationTimeTips = "小于1分钟"）：
            // 车已经在最后一站区间里，上游这时不给分钟数。以前把它当成无预测，页面就退成
            // 「1站 · 暂无到站时间」，既丢了「即将进站」，又和首页的分钟数格式不一致。
            val arriving = minutes == 0.0 && stopsAway <= 1
            val order = if (arriving) targetOrder else (targetOrder - stopsAway).coerceAtLeast(1)
            val etaSeconds = when {
                arriving -> ArrivalRules.IMMINENT_ETA_RANGE.last
                minutes > 0.0 -> (minutes * 60).roundToInt()
                else -> -1
            }
            val busNumber = e.optString("busNumber")
            buses.add(
                LiveBus(
                    busId = busNumber.ifBlank { "${ref.lineName}_$i" },
                    plateOrFleetNo = busNumber,
                    order = order,
                    isArrived = arriving && stopsAway == 0,
                    distanceToTargetMeters = e.optInt("busToStationDistance", -1).takeIf { it >= 0 },
                    etaSeconds = etaSeconds,
                    nextStopName = e.optString("busToStationName").takeIf { it.isNotBlank() }
                )
            )
        }
        return buses
    }

    /** 附近站的同名站台数；探不出来按 1（首页就不写「N 个同名站台」） */
    private suspend fun nearbyPlatformCount(
        normalizedCity: String,
        stationName: String,
        stop: NearbyStop
    ): Int {
        if (stop.lines.isEmpty()) return 1
        return try {
            discoverPlatformCoords(normalizedCity, stationName, stop, NEARBY_PLATFORM_PROBE_LINES)
                .size.coerceAtLeast(1)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            1
        }
    }

    /**
     * CMD=103：站表、首末班与票价等静态数据
     */
    private suspend fun fetchRouteStatic(
        cityCode: String,
        cityName: String,
        lineName: String,
        dirStr: String
    ): RouteStatic {
        val routeJson = callApi(
            mapOf(
                "CMD" to "103",
                "CITYNAME" to cityName,
                "CITYCODE" to cityCode,
                "LINENAME" to lineName,
                "DIRECTION" to dirStr,
                "CITYKEY" to ""
            )
        )

        val commonts = routeJson.optString("commonts")
        val priceMatch = PRICE_REGEX.find(commonts)
        val price = priceMatch?.groupValues?.getOrNull(1) ?: ""

        val firstLastArr = routeJson.optJSONArray("firstLast")
        val firstTime = firstLastArr?.optJSONObject(0)?.optString("first")
            ?: routeJson.optString("beginTime")
        val lastTime = firstLastArr?.optJSONObject(0)?.optString("last")
            ?: routeJson.optString("endTime")

        val dataArr = routeJson.optJSONArray("data") ?: JSONArray()
        val stopsList = ArrayList<BusStop>()
        for (i in 0 until dataArr.length()) {
            val st = dataArr.getJSONObject(i)
            val stStatus = st.optInt("stationsStatus", 1)
            // 0 = 暂时不停靠：和车来了用同一句「该站不停靠」，界面才好统一标出来
            val suspended = stStatus == 0
            val statusNote = when (stStatus) {
                0 -> BusStop.SUSPENDED_NOTE
                2 -> "只上不下"
                3 -> "只下不上"
                4 -> "临时停靠"
                5 -> "响应式停靠"
                6 -> "响铃式停靠"
                7 -> "招手即停"
                8 -> "大站车停靠"
                else -> null
            }
            val order = st.optInt("stationOrder", i + 1)
            val (stLat, stLng) = inboundLatLng(
                st.optDouble("station_lat", 0.0),
                st.optDouble("station_lon", 0.0)
            )
            stopsList.add(
                BusStop(
                    stopId = order.toString(),
                    name = st.optString("stationName"),
                    order = order,
                    wgsLat = stLat,
                    wgsLng = stLng,
                    statusNote = statusNote,
                    isSuspended = suspended
                )
            )
        }
        return RouteStatic(
            routeId = routeJson.optString("routeId"),
            price = price,
            firstTime = firstTime,
            lastTime = lastTime,
            stops = stopsList
        )
    }

    private fun routeStaticKey(cityCode: String, cityName: String, lineName: String, dirStr: String): String =
        "$cityCode|$cityName|$lineName|$dirStr"

    /** CMD=103 静态数据：线路详情和时刻表共用同一份 12 小时缓存 */
    private suspend fun loadRouteStatic(
        cityCode: String,
        cityName: String,
        lineName: String,
        dirStr: String
    ): RouteStatic {
        val key = routeStaticKey(cityCode, cityName, lineName, dirStr)
        return routeStaticCache.get(key) {
            fetchRouteStatic(cityCode, cityName, lineName, dirStr)
        }
    }

    /**
     * 获取掌上公交线路详情（解析 mg:${cityCode}:${cityName}:${lineName}:${dir}）
     * 调用 CMD=103 获取站表/首末班/票价，调用 CMD=104 获取在途车辆及到站时间，使用 RouteProjectionMath 计算站间比例
     */
    suspend fun getLineDetail(lineId: String, targetOrder: Int? = null): BusLineDetail = withContext(Dispatchers.IO) {
        val ref = MygolbsIds.parseLineId(lineId)
            ?: throw IllegalArgumentException("Invalid Mygolbs lineId: $lineId. Expected format: mg:cityCode:cityName:lineName:dir")
        val cityCode = ref.cityCode
        val cityName = normalizeCityName(ref.cityName)
        val lineName = ref.lineName
        val dirStr = ref.direction

        // 1. 获取站表与基础信息 (CMD=103)：静态数据按线路方向缓存 12 小时，轮询时只调 CMD=104
        val routeStaticKey = routeStaticKey(cityCode, cityName, lineName, dirStr)
        val routeStatic = loadRouteStatic(cityCode, cityName, lineName, dirStr)
        if (routeStatic.stops.isEmpty()) {
            // 空站表不缓存 12 小时，下次重新拉取
            routeStaticCache.invalidate(routeStaticKey)
        }
        val price = routeStatic.price
        val firstTime = routeStatic.firstTime
        val lastTime = routeStatic.lastTime
        val stopsList = routeStatic.stops

        val totalStops = stopsList.size
        val effectiveTargetOrder = if (targetOrder != null && targetOrder > 0) targetOrder else totalStops

        // 2. 获取实时在途车辆与到站估计 (CMD=104)
        val realtimeJson = callApi(
            mapOf(
                "CMD" to "104",
                "CITYNAME" to cityName,
                "CITYCODE" to cityCode,
                "LINENAME" to lineName,
                "DIRECTION" to dirStr,
                "STATIONORDER" to effectiveTargetOrder.toString(),
                "CITYKEY" to ""
            )
        )

        val runState = realtimeJson.optInt("runState", 0)
        val hasReal = realtimeJson.optInt("hasReal", 1)

        // CMD=104 顶层 planTime 是「起点预计发车」，对应车来了的 preArrivalTime。
        // 首页收藏卡「没车时显示下一班」靠的就是这个字段。
        val planTime = realtimeJson.optString("planTime").trim().takeIf { it.isNotBlank() }

        // 解析逐站到站预测 (routeOnStationRTimeInfoList)
        val onStationArr = realtimeJson.optJSONArray("routeOnStationRTimeInfoList") ?: JSONArray()
        val etaMap = HashMap<String, Double>() // busNumber -> 分钟
        val distanceMap = HashMap<String, Int>() // busNumber -> 到本站距离（米）
        for (i in 0 until onStationArr.length()) {
            val e = onStationArr.getJSONObject(i)
            val bNum = e.optString("busNumber")
            if (bNum.isNotBlank()) {
                // 缺字段给 -1，不能给 0：0 在上游表示「小于 1 分钟」，会被当成即将进站
                etaMap[bNum] = e.optDouble("busToStationTime", -1.0)
                // 上游偶尔给 0；0 米没有展示价值，按缺省处理
                e.optInt("busToStationDistance", -1).takeIf { it > 0 }?.let { distanceMap[bNum] = it }
            }
        }

        // 逐段路况速度（km/h），下标 = 站序 index，对应「从这一站驶往下一站」那一段。
        // 上游 speedlist 每条 {co:"green"/..., speed: 811.0}，speed 单位是**米/分钟**
        // （实测厦门快2路 811 → 48.7 km/h，与 BRT 专用道巡航速度相符；若按 km/h 直读会是 811，荒谬）。
        // co 是路况色，green = 畅通。数组比站数少 1（最后一段没有"下一站"）。
        val segmentSpeedKmh = parseSegmentSpeeds(realtimeJson)

        // 解析全线车辆并进行站间比例计算
        val listArr = realtimeJson.optJSONArray("list") ?: JSONArray()
        val liveBuses = ArrayList<LiveBus>()
        for (i in 0 until listArr.length()) {
            val b = listArr.getJSONObject(i)
            val busNumber = b.optString("busNumber")
            val bIndex = b.optInt("index", 0)
            val bOrder = bIndex + 1
            val statusType = b.optString("statusType")
            // statusType == "0" 是上游的「到站」标记，但它只说明车到了**它自己 index+1 那一站**，
            // 不代表到了用户选中的站。这里补一层几何核对：车必须真的越过了自己那一站的站台。
            // 实测两个信号一致：st=0 的 42 辆里 26 辆几何上正停在站台、其余在站前 100 米内；
            // st=2 的 98 辆没有一辆越过站台。
            val isArrivedByUpstream = (statusType == "0")
            // 车辆坐标与站序坐标必须在同一基准上算里程，统一换成 WGS-84
            val (bLat, bLng) = inboundLatLng(
                b.optDouble("bus_lat", 0.0),
                b.optDouble("bus_lng", 0.0)
            )
            // list 里的 stationName 就是这辆车当前所在 / 正开往的站，和车来了 nextStationName 对齐
            val nextStopName = b.optString("stationName").takeIf { it.isNotBlank() }

            val prevStop = stopsList.find { it.order == bOrder - 1 }
            val curTargetStop = stopsList.find { it.order == bOrder }

            // 沿线路算「越过自己那一站的站台多少米」：负数 = 还没到，正数 = 已经开过去。
            // 这是到站判定的几何依据，和「用户选中哪一站」无关，也和 statusType 无关——
            // 两者只在判得出几何时互相印证，判不出（坐标缺失 / 车不在这条线上）时以上游标记为准。
            val pastOwnStop = ArrivalRules.metersPastStop(
                bus = LiveBus(busId = busNumber, plateOrFleetNo = busNumber, order = bOrder, wgsLat = bLat, wgsLng = bLng),
                stop = curTargetStop,
                previous = prevStop
            )
            val isArrived = when {
                pastOwnStop != null -> pastOwnStop >= -ArrivalRules.STOPPED_PAST_STOP_METERS
                else -> isArrivedByUpstream
            }
            val segmentProgress = RouteProjectionMath.computeSegmentProgress(
                busLat = bLat,
                busLng = bLng,
                isArrived = isArrived,
                prevStop = prevStop,
                targetStop = curTargetStop
            )

            val etaMin = etaMap[busNumber]
            val etaSeconds = when {
                // busToStationTime = 0 是「小于 1 分钟」（busToStationTimeTips = "小于1分钟"），
                // 不是没有预测：线路页以前因此显示「下一站 · 暂无到站时间」，
                // 而同一辆车在首页是「到站了」，两个页面说法不一致。
                etaMin == 0.0 -> ArrivalRules.IMMINENT_ETA_RANGE.last
                etaMin != null && etaMin >= 1.0 -> (etaMin * 60).toInt()
                etaMin != null && etaMin > 0.0 -> 60
                else -> -1
            }
            val etaText = if (etaSeconds > 0) RouteProjectionMath.formatEtaText(etaSeconds, isArrived && bOrder == effectiveTargetOrder) else null

            liveBuses.add(
                LiveBus(
                    busId = busNumber,
                    plateOrFleetNo = sanitizeBusPlate(busNumber),
                    order = bOrder,
                    segmentProgress = segmentProgress,
                    isArrived = isArrived,
                    wgsLat = bLat,
                    wgsLng = bLng,
                    // 车速只在**车辆真正在途**时给：
                    // speedlist 是「这一段路的通行速度」，不是这辆车的瞬时速度。实测有 8 辆车
                    // 停在站台 6~46 米内（statusType=0，实际速度接近 0），却拿到了 39~52 km/h。
                    // 停站的车显示 48 km/h 会误导用户，所以 isArrived 时给 0（UI 侧 > 0 才显示）。
                    speedKmh = if (isArrived) 0.0 else segmentSpeedKmh.getOrElse(bIndex) { 0.0 },
                    capacityLevel = -1,
                    distanceToTargetMeters = distanceMap[busNumber],
                    etaSeconds = etaSeconds,
                    expectedArrivalTimeText = etaText,
                    nextStopName = nextStopName
                )
            )
        }

        // 候车站前面还有车就不动；车都过了本站才按首末班判运营状态：
        // 末班之后显示「末班已过」，首班之前显示「等待发车」。
        val hasUpcomingBus = liveBuses.any { it.order <= effectiveTargetOrder }
        val serviceState = if (hasUpcomingBus) {
            ServiceHours.State.UNKNOWN
        } else {
            ServiceHours.state(
                nowHHMM = beijingNowHHMM(),
                windows = listOf(ServiceHours.Window(firstTime, lastTime))
            )
        }
        val operatingState = when {
            runState == 1 -> LineOperatingState.SUSPENDED
            hasReal == 0 -> LineOperatingState.NO_REALTIME
            serviceState == ServiceHours.State.AFTER_LAST -> LineOperatingState.ENDED
            serviceState == ServiceHours.State.BEFORE_FIRST -> LineOperatingState.WAITING
            else -> LineOperatingState.RUNNING
        }
        val statusDescription = when {
            runState == 1 -> "该线路已停运"
            hasReal == 0 -> "该线路未开通实时数据查询"
            serviceState == ServiceHours.State.AFTER_LAST -> "末班已过"
            serviceState == ServiceHours.State.BEFORE_FIRST -> "等待发车"
            else -> ""
        }

        val startStop = stopsList.firstOrNull()?.name ?: ""
        val endStop = stopsList.lastOrNull()?.name ?: ""

        val currentDirection = BusLineDirection(
            lineId = lineId,
            name = lineName,
            lineNo = lineName,
            direction = if (dirStr == "1") 0 else 1,
            startStop = startStop,
            endStop = endStop,
            firstTime = firstTime,
            lastTime = lastTime,
            price = price,
            source = DataSourceType.MYGOLBS,
            mygolbsCityCode = cityCode,
            mygolbsCityName = cityName
        )

        val revDirInt = if (dirStr == "1") 2 else 1
        val reverseDirection = BusLineDirection(
            lineId = "mg:$cityCode:$cityName:$lineName:$revDirInt",
            name = lineName,
            lineNo = lineName,
            direction = if (dirStr == "1") 1 else 0,
            startStop = endStop,
            endStop = startStop,
            firstTime = firstTime,
            lastTime = lastTime,
            price = price,
            source = DataSourceType.MYGOLBS,
            mygolbsCityCode = cityCode,
            mygolbsCityName = cityName
        )

        BusLineDetail(
            line = currentDirection,
            reverseDirection = reverseDirection,
            stops = stopsList,
            buses = liveBuses,
            operatingState = operatingState,
            statusDescription = statusDescription,
            nextDepartureFromStart = planTime,
            targetOrder = targetOrder ?: 0,
            updatedAtMillis = wallClock.now().toEpochMilliseconds()
        )
    }

    /**
     * 首站发车时刻表（CMD=207）。
     *
     * 以前掌上公交这里只返回一句「暂不提供」，但上游其实有完整班表：
     * `list[].group` 是时段（如 07:43~10:00），`list[].times[].time` 是班次，
     * `special=1` 表示计划班次、0 表示按历史数据推算。ROUTEID 从 CMD=103 的 routeId 取。
     */
    suspend fun getTimetable(
        cityCode: String,
        cityName: String,
        line: BusLineDirection,
        atTimeHHMM: String? = null
    ): LineTimetable = withContext(Dispatchers.IO) {
        val ref = MygolbsIds.lineRef(line.lineId)
        // 线路 id 里带的就是这条线真正的城市；收藏里的线路可能不属于当前选中的城市，
        // 所以优先用 id 里的城市名，只有 id 里没有时才退回调用方给的城市。
        val effectiveCity = normalizeCityName(
            ref?.cityName?.takeIf { it.isNotBlank() } ?: cityName
        )
        val lineName = line.name.ifBlank { ref?.lineName.orEmpty() }
        val direction = ref?.direction ?: if (line.direction == 0) "1" else "2"
        // 附近站来的 id 城市码是 0（占位），这时才用调用方的真实城市码
        val effectiveCode = ref?.cityCode?.takeIf { it.isNotBlank() && it != "0" } ?: cityCode

        if (lineName.isBlank() || effectiveCity.isBlank()) {
            return@withContext fallbackTimetable(line, null, lineName)
        }

        // 103 可能已经在看线路详情时拉过，命中 12 小时缓存就只多打一次 207
        val static = runCatching {
            loadRouteStatic(effectiveCode, effectiveCity, lineName, direction)
        }.getOrNull()
        val routeId = static?.routeId.orEmpty()
        if (routeId.isBlank()) {
            return@withContext fallbackTimetable(line, static, lineName)
        }

        val raw = runCatching {
            timetableCache.get("$routeId|$direction") {
                fetchTimetable(effectiveCity, direction, routeId)
            }
        }.getOrNull()

        if (raw == null || raw.departures.isEmpty()) {
            return@withContext fallbackTimetable(line, static, lineName)
        }

        val reference = atTimeHHMM?.let { TimetableRules.normalizeClock(it) } ?: beijingNowHHMM()
        val resolved = TimetableRules.resolveNext(
            todayDepartures = raw.departures,
            yesterdayDepartures = emptyList(),
            referenceHHMM = reference,
            strict = atTimeHHMM != null
        )
        val next = raw.nextTime ?: resolved.time

        LineTimetable(
            lineId = line.lineId,
            lineName = lineName,
            nextDeparture = next,
            nextDepartureSource = when {
                next == null -> null
                // special=1 是计划班次，0/缺省是按历史数据推算
                raw.special == "1" -> "计划发车时间"
                else -> "历史推算班次"
            },
            todayDepartures = raw.departures,
            segments = raw.segments,
            depDesc = if (raw.special == "1") TIMETABLE_PLANNED_DESC else TIMETABLE_HISTORY_DESC
        )
    }

    private suspend fun fetchTimetable(
        cityName: String,
        direction: String,
        routeId: String
    ): TimetableRaw {
        val json = callApi(
            mapOf(
                "CMD" to "207",
                "CITYNAME" to cityName,
                "DIRECTION" to direction,
                "ROUTEID" to routeId,
                "CITYKEY" to ""
            )
        )

        val list = json.optJSONArray("list") ?: JSONArray()
        val departures = ArrayList<String>()
        val segments = ArrayList<TimetableSegment>()
        for (i in 0 until list.length()) {
            val group = list.optJSONObject(i) ?: continue
            val times = group.optJSONArray("times") ?: continue
            val groupTimes = ArrayList<String>()
            for (j in 0 until times.length()) {
                val item = times.optJSONObject(j) ?: continue
                // isDelete=1 是临时取消的班次，接口里带删除线；我们没有删除线样式，直接不展示
                if (item.optInt("isDelete", 0) == 1) continue
                val clock = TimetableRules.normalizeClock(item.optString("time")) ?: continue
                groupTimes.add(clock)
            }
            groupTimes.sort()
            departures.addAll(groupTimes)
            val (fromTime, toTime) = parseTimetableGroup(group.optString("group"))
            segments.add(
                TimetableSegment(
                    fromTime = fromTime,
                    toTime = toTime,
                    intervalTips = when (group.optInt("peak", 0)) {
                        1 -> "早高峰"
                        2 -> "晚高峰"
                        else -> ""
                    },
                    departures = groupTimes
                )
            )
        }
        departures.sort()

        return TimetableRaw(
            departures = departures,
            segments = segments,
            nextTime = TimetableRules.normalizeClock(json.optString("nextTime")),
            special = json.optString("special").ifBlank { "0" }
        )
    }

    private fun parseTimetableGroup(group: String): Pair<String, String> {
        val clean = group.trim()
        if (clean.isBlank()) return "" to ""
        val separator = when {
            clean.contains('~') -> '~'
            clean.contains('～') -> '～'
            else -> return clean to ""
        }
        return clean.substringBefore(separator).trim() to clean.substringAfter(separator).trim()
    }

    private fun fallbackTimetable(
        line: BusLineDirection,
        static: RouteStatic?,
        lineName: String
    ): LineTimetable {
        val first = static?.firstTime?.takeIf { it.isNotBlank() } ?: line.firstTime
        val last = static?.lastTime?.takeIf { it.isNotBlank() } ?: line.lastTime
        val desc = if (first.isNotBlank() || last.isNotBlank()) {
            "$TIMETABLE_FALLBACK：${first.ifBlank { "--" }} - ${last.ifBlank { "--" }}"
        } else {
            TIMETABLE_FALLBACK
        }
        return LineTimetable(
            lineId = line.lineId,
            lineName = lineName.ifBlank { line.name },
            depDesc = desc
        )
    }

    private fun beijingNowHHMM(): String {
        val now = wallClock.now().toLocalDateTime(BEIJING)
        return "${now.hour.toString().padStart(2, '0')}:${now.minute.toString().padStart(2, '0')}"
    }
}
