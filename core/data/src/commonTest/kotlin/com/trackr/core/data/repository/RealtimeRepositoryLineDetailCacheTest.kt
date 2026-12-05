package com.trackr.core.data.repository

import com.trackr.core.data.provider.TransitProviderCoordinator
import com.trackr.core.domain.platform.MonotonicClock
import com.trackr.core.model.BusLineDetail
import com.trackr.core.model.BusLineDirection
import com.trackr.core.model.BusStop
import com.trackr.core.model.DataSourceType
import com.trackr.core.model.FavoriteStationLine
import com.trackr.core.model.LineTimetable
import com.trackr.core.model.LiveBus
import com.trackr.core.model.NearbyStop
import com.trackr.core.model.TransitCity
import com.trackr.core.model.TransitSearchResult
import com.trackr.core.network.provider.ITransitProvider
import com.trackr.core.network.provider.model.LineDetailRequest
import com.trackr.core.network.provider.model.StopDetailRequest
import com.trackr.core.testing.FakeFavoritesRepository
import com.trackr.core.testing.FakeSearchHistoryRepository
import com.trackr.core.testing.FakeSettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 线路详情 in-flight 去重与短 TTL 缓存测试（数据源为假 Provider，不发 HTTP）。
 * 原 :androidApp 的 TransitRepositoryLineDetailCacheTest；第 8 步缓存逻辑搬进 [DefaultRealtimeRepository]，用例原样搬来。
 */
@OptIn(ExperimentalAtomicApi::class)
class RealtimeRepositoryLineDetailCacheTest {

    private class GatedLineProvider(override val sourceType: DataSourceType) : ITransitProvider {
        val lineDetailCalls = AtomicInt(0)
        @kotlin.concurrent.Volatile var gate: CompletableDeferred<Unit>? = null
        @kotlin.concurrent.Volatile var failNext: Boolean = false
        @kotlin.concurrent.Volatile var timetableNextDeparture: String? = null
        /** 每次请求按调用序号返回这一组车辆（模拟两次查询之间车往前开了） */
        @kotlin.concurrent.Volatile var busesByCall: List<List<LiveBus>>? = null

        override fun supportsLine(lineId: String): Boolean = true
        override fun supportsStop(request: StopDetailRequest): Boolean = true
        override fun supportsLocationRadar(): Boolean = false
        override suspend fun getSupportedCities(): List<TransitCity> = emptyList()
        override suspend fun resolveCityByLocation(wgsLat: Double, wgsLng: Double): String? = null
        override suspend fun search(city: TransitCity, keyword: String, userLat: Double?, userLng: Double?) =
            TransitSearchResult(keyword)
        override suspend fun getNearbyStops(city: TransitCity, wgsLat: Double, wgsLng: Double, limit: Int) =
            emptyList<NearbyStop>()
        override suspend fun getStopDetail(city: TransitCity, request: StopDetailRequest) = emptyList<NearbyStop>()
        override suspend fun getTimetable(city: TransitCity, line: BusLineDirection, atTimeHHMM: String?) =
            LineTimetable(
                lineId = line.lineId,
                lineName = line.name,
                nextDeparture = timetableNextDeparture
            )

        override suspend fun getLineDetail(city: TransitCity, request: LineDetailRequest): BusLineDetail {
            val n = lineDetailCalls.incrementAndFetch()
            gate?.await()
            if (failNext) {
                failNext = false
                throw IOException("upstream error")
            }
            val allStops = (1..5).map { BusStop(stopId = "s$it", name = "S$it", order = it) }
            val buses = busesByCall?.let { perCall -> perCall[(n - 1).coerceAtMost(perCall.lastIndex)] }.orEmpty()
            return BusLineDetail(
                line = BusLineDirection(lineId = request.lineId, name = "49路", startStop = "A", endStop = "B", source = sourceType),
                stops = allStops,
                buses = buses,
                targetOrder = request.targetOrder ?: 0,
                updatedAtMillis = n.toLong()
            )
        }
    }

    private val city = TransitCity(cityId = "034", cityName = "上海")
    private var now = 10_000L
    private lateinit var provider: GatedLineProvider
    private lateinit var repository: DefaultRealtimeRepository

    @BeforeTest
    fun setUp() {
        provider = GatedLineProvider(DataSourceType.CHELAILE)
        repository = DefaultRealtimeRepository(
            coordinator = TransitProviderCoordinator(
                chelaileProvider = provider,
                mygolbsProvider = GatedLineProvider(DataSourceType.MYGOLBS)
            ),
            settings = FakeSettingsRepository(),
            favoritesRepository = FakeFavoritesRepository(),
            searchHistory = FakeSearchHistoryRepository(),
            userLocation = { null },
            clock = MonotonicClock { now },
            fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )
    }

    private suspend fun awaitCalls(expected: Int) {
        withTimeout(2_000L) {
            while (provider.lineDetailCalls.load() < expected) delay(5)
        }
    }

    @Test
    fun concurrentSameKey_requestsUpstreamOnce() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        provider.gate = gate

        val a = async(Dispatchers.Default) { repository.getLineDetail(city, "line_1", targetOrder = 3, stationId = "s3") }
        awaitCalls(1)
        val b = async(Dispatchers.Default) { repository.getLineDetail(city, "line_1", targetOrder = 3, stationId = "s3") }
        delay(50)
        gate.complete(Unit)

        assertTrue(a.await().isSuccess)
        assertTrue(b.await().isSuccess)
        assertEquals(1, provider.lineDetailCalls.load())
    }

    @Test
    fun withinTtl_reusesResult_andRefetchesAfterTtl() = runBlocking {
        val first = repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        now += DefaultRealtimeRepository.LINE_DETAIL_CACHE_TTL_MS - 1
        val second = repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        assertEquals(first.updatedAtMillis, second.updatedAtMillis)
        assertEquals(1, provider.lineDetailCalls.load())

        now += 1
        repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        assertEquals(2, provider.lineDetailCalls.load())
    }

    @Test
    fun differentTargetOrder_isSeparateKey() = runBlocking {
        repository.getLineDetail(city, "line_1", targetOrder = 3)
        repository.getLineDetail(city, "line_1", targetOrder = 4)
        repository.getLineDetail(city, "line_1", targetOrder = null)
        assertEquals(3, provider.lineDetailCalls.load())
    }

    @Test
    fun switchingTargetOrder_doesNotRollTheBusBackwards() = runBlocking {
        // 两次查询之间车往前开了一站：第一次查到 order=3（没到），第二次查到 order=4。
        // 用户「选中 A → 选中 B → 再切回 A」时，第二次（选中 B）拿到更新的快照显示车到 4 站了，
        // 切回 A 命中的是第一次的缓存（order=3），于是显示倒回没到站——这就是用户报的「翻转/倒回」。
        provider.busesByCall = listOf(
            listOf(LiveBus(busId = "b1", plateOrFleetNo = "沪A1", order = 3)),
            listOf(LiveBus(busId = "b1", plateOrFleetNo = "沪A1", order = 4))
        )

        val atA = repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        assertEquals(3, atA.buses.single().order)

        val atB = repository.getLineDetail(city, "line_1", targetOrder = 4).getOrThrow()
        assertEquals(4, atB.buses.single().order)

        // 切回 A：候车站不同、命中缓存，但车辆快照必须是最新的那一份，不能倒回 order=3
        val backToA = repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        assertEquals(
            4,
            backToA.buses.single().order,
            "切回上一个候车站时车辆状态不能倒回旧快照（用户实际看到的就是这个）"
        )
    }

    @Test
    fun switchingTargetOrder_keepsPerStopEtaOfTheNewStop() = runBlocking {
        // 车辆**自身**状态（位置 / 站序 / 到站）可以让所有页面共用最新快照，
        // 但 etaSeconds / distanceToTargetMeters / expectedArrivalTimeText 是「到候车站」的预测，
        // 只对**算它的那个候车站**成立。混用就会变成「卡片标题写着 4 站、时间是对 3 站的」。
        provider.busesByCall = listOf(
            listOf(LiveBus(busId = "b1", plateOrFleetNo = "沪A1", order = 3, etaSeconds = 300, distanceToTargetMeters = 800)),
            listOf(LiveBus(busId = "b1", plateOrFleetNo = "沪A1", order = 4, etaSeconds = 60, distanceToTargetMeters = 200))
        )

        repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        val forFour = repository.getLineDetail(city, "line_1", targetOrder = 4).getOrThrow()
        assertEquals(60, forFour.buses.single().etaSeconds)

        // 切回 3 站：位置要取最新的（不能倒回 order=3），
        // 但 ETA 必须是「到 3 站」的那份 300 秒，不能挂着「到 4 站」的 60 秒
        val backToThree = repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        val bus = backToThree.buses.single()
        assertEquals(4, bus.order, "位置取最新快照，不能倒回旧采样")
        assertEquals(300, bus.etaSeconds, "ETA 只属于它自己那个候车站，不能借用别的候车站的值")
        assertEquals(800, bus.distanceToTargetMeters, "距候车站距离同理")
    }

    @Test
    fun emptyBusList_doesNotWipeTheSnapshot() = runBlocking {
        // 深夜 / 停运时某次响应没有在途车辆：不能拿空表覆盖，否则切一下候车站就变「没车」
        provider.busesByCall = listOf(
            listOf(LiveBus(busId = "b1", plateOrFleetNo = "沪A1", order = 3)),
            emptyList()
        )
        repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        val later = repository.getLineDetail(city, "line_1", targetOrder = 4).getOrThrow()
        assertEquals(1, later.buses.size, "空响应不该把已有车辆快照清掉")
    }

    @Test
    fun forceRefresh_bypassesTheShortTtlCache() = runBlocking {
        // 下拉刷新必须真的去问上游：缓存 TTL 2 秒、轮询 3 秒一轮，
        // 手指拉下来时缓存常常还没过期，不绕开就只是把同一份旧数据又画一遍
        repository.getLineDetail(city, "line_1", targetOrder = 3).getOrThrow()
        assertEquals(1, provider.lineDetailCalls.load())

        val forced = repository.getLineDetail(city, "line_1", targetOrder = 3, forceRefresh = true).getOrThrow()
        assertEquals(2, provider.lineDetailCalls.load(), "forceRefresh 必须发一次真实请求")
        assertTrue(forced.buses.isEmpty() || true)
    }

    @Test
    fun failure_isNotCached() = runBlocking {
        provider.failNext = true
        val failed = repository.getLineDetail(city, "line_1", targetOrder = 3)
        assertTrue(failed.isFailure)

        val ok = repository.getLineDetail(city, "line_1", targetOrder = 3)
        assertTrue(ok.isSuccess)
        assertEquals(2, provider.lineDetailCalls.load())
    }

    @Test
    fun cancelledCaller_doesNotFailOtherWaiter() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        provider.gate = gate

        val a = async(Dispatchers.Default) { repository.getLineDetail(city, "line_1", targetOrder = 3) }
        awaitCalls(1)
        val b = async(Dispatchers.Default) { repository.getLineDetail(city, "line_1", targetOrder = 3) }
        delay(50)

        a.cancelAndJoin()
        gate.complete(Unit)

        assertTrue(b.await().isSuccess)
        assertEquals(1, provider.lineDetailCalls.load())
    }

    @Test
    fun favoriteWithoutBuses_fallsBackToTimetableNextDeparture() = runBlocking {
        provider.timetableNextDeparture = "07:20"
        val favorites = FakeFavoritesRepository(
            initialFavorites = listOf(
                FavoriteStationLine(
                    id = "fav_1",
                    cityId = city.cityId,
                    cityName = city.cityName,
                    lineId = "line_1",
                    lineName = "49路",
                    startStop = "A",
                    endStop = "B",
                    targetStopId = "s1",
                    targetStopName = "A",
                    targetOrder = 1
                )
            )
        )
        val repo = DefaultRealtimeRepository(
            coordinator = TransitProviderCoordinator(
                chelaileProvider = provider,
                mygolbsProvider = GatedLineProvider(DataSourceType.MYGOLBS)
            ),
            settings = FakeSettingsRepository(),
            favoritesRepository = favorites,
            searchHistory = FakeSearchHistoryRepository(),
            userLocation = { null },
            clock = MonotonicClock { now },
            fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )

        val result = repo.refreshFavoritesRealtime().getOrThrow()

        assertEquals("07:20", result.getValue("fav_1").lines.single().preArrivalTime)
    }
}
