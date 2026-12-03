package com.trackr.ui.screens.stopdetail

import com.trackr.core.data.repository.DefaultTrackingRepository
import com.trackr.core.data.repository.InMemoryTrackingSessionStore
import com.trackr.core.data.repository.RealtimeRepository
import com.trackr.core.domain.arrival.ArrivalTone
import com.trackr.core.domain.platform.ExternalMapApp
import com.trackr.core.domain.tracking.WatchTogetherRoute
import com.trackr.core.model.BoardChoice
import com.trackr.core.model.BoardOption
import com.trackr.core.model.BusLineDirection
import com.trackr.core.model.DataSourceType
import com.trackr.core.model.FavoriteStation
import com.trackr.core.model.LegPhase
import com.trackr.core.model.LiveBus
import com.trackr.core.model.NearbyStop
import com.trackr.core.model.NearbyStopLineStatus
import com.trackr.core.model.TrackingTarget
import com.trackr.core.model.TransitCity
import com.trackr.core.model.TransitCodeProvider
import com.trackr.core.model.WatchLine
import com.trackr.core.model.WatchedLine
import com.trackr.core.testing.FakeExternalMapNavigator
import com.trackr.core.testing.FakeFavoritesRepository
import com.trackr.core.testing.FakeRealtimeRepository
import com.trackr.core.testing.FakeSettingsRepository
import com.trackr.core.testing.FakeTrackingController
import com.trackr.core.testing.FakeTransitCodeLauncher
import com.trackr.core.testing.FakeUserLocationStore
import com.trackr.core.testing.MainDispatcherHolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 记录站点请求次数、可挂起请求的仓库包装（其余行为委托给 FakeRealtimeRepository）
 */
private class CountingStopRepository(
    private val delegate: FakeRealtimeRepository
) : RealtimeRepository by delegate {
    val stopDetailCities = mutableListOf<TransitCity>()
    val stopDetailPhysicalIds = mutableListOf<String?>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun getStopDetail(
        city: TransitCity,
        stopId: String?,
        stopName: String?,
        physicalStId: String?,
        namesakeStId: String?,
        stationLat: Double?,
        stationLng: Double?,
        userLat: Double?,
        userLng: Double?
    ): Result<List<NearbyStop>> {
        stopDetailCities += city
        stopDetailPhysicalIds += physicalStId
        gate?.await()
        return delegate.getStopDetail(city, stopId, stopName, physicalStId, namesakeStId, stationLat, stationLng, userLat, userLng)
    }
}

/**
 * 按查询参数返回不同站台列表的仓库：模拟真实 Provider —— 车来了只给被查的那个物理站台完整线路，
 * 同站的其他站台是占位，且对没带 `physicalStId` 的站台会用查询用的 id 兜底。
 */
private class PlatformStopRepository(
    private val delegate: FakeRealtimeRepository,
    private val respond: (queriedPhysicalStId: String?) -> List<NearbyStop>
) : RealtimeRepository by delegate {
    val queriedPhysicalIds = mutableListOf<String?>()

    override suspend fun getStopDetail(
        city: TransitCity,
        stopId: String?,
        stopName: String?,
        physicalStId: String?,
        namesakeStId: String?,
        stationLat: Double?,
        stationLng: Double?,
        userLat: Double?,
        userLng: Double?
    ): Result<List<NearbyStop>> {
        queriedPhysicalIds += physicalStId
        return Result.success(respond(physicalStId))
    }
}

/** 造一个只有一个站台的 NearbyStop，用线路号区分是哪个站台 */
private fun platformStop(
    stopId: String,
    physicalStId: String?,
    lineId: String,
    lineName: String
) = NearbyStop(
    stopId = stopId,
    name = "人民广场",
    physicalStId = physicalStId,
    lines = listOf(
        NearbyStopLineStatus(
            line = BusLineDirection(
                lineId = lineId,
                name = lineName,
                startStop = "甲站",
                endStop = "乙站",
                source = DataSourceType.CHELAILE
            ),
            targetOrder = 1,
            targetStopId = stopId,
            targetStopName = "人民广场"
        )
    )
)

@OptIn(ExperimentalCoroutinesApi::class)
class StopDetailViewModelTest {
    private val main = MainDispatcherHolder()

    private lateinit var settings: FakeSettingsRepository
    private lateinit var favorites: FakeFavoritesRepository
    private lateinit var fakeRepository: FakeRealtimeRepository
    private lateinit var controller: FakeTrackingController
    private lateinit var launcher: FakeTransitCodeLauncher
    private lateinit var mapNavigator: FakeExternalMapNavigator
    private var trackingRepository: DefaultTrackingRepository? = null
    private val userLocationStore = FakeUserLocationStore()
    private val defaultCity = TransitCity(cityId = "034", cityName = "上海")

    private fun line(id: String, name: String, end: String, start: String = "起点") = BusLineDirection(
        lineId = id,
        name = name,
        startStop = start,
        endStop = end,
        firstTime = "05:30",
        lastTime = "23:00",
        source = DataSourceType.CHELAILE
    )

    private val sampleStop1 = NearbyStop(
        stopId = "stop_001",
        name = "人民广场（广东路）",
        physicalStId = "phy_01",
        wgsLat = 31.23,
        wgsLng = 121.47,
        lines = listOf(
            NearbyStopLineStatus(
                line = BusLineDirection(
                    lineId = "line_49",
                    name = "49路",
                    startStop = "汉口路",
                    endStop = "上海体育馆",
                    source = DataSourceType.CHELAILE
                ),
                targetOrder = 2,
                targetStopId = "stop_001",
                targetStopName = "人民广场（广东路）",
                statusText = "即将到站"
            ),
            NearbyStopLineStatus(
                line = line("line_71", "71路", "上海体育馆"),
                targetOrder = 6,
                targetStopId = "stop_001_71",
                targetStopName = "人民广场（广东路）",
                approachingBuses = listOf(LiveBus(busId = "b71", plateOrFleetNo = "沪A·71001", order = 3, etaSeconds = 480))
            ),
            NearbyStopLineStatus(
                line = line("", "临时线", "某地"),
                targetOrder = 0,
                targetStopId = "",
                targetStopName = "人民广场（广东路）"
            )
        )
    )

    private val sampleStop2 = NearbyStop(
        stopId = "stop_002",
        name = "人民广场（福州路）",
        physicalStId = "phy_02",
        lines = listOf(
            NearbyStopLineStatus(
                line = BusLineDirection(
                    lineId = "line_18",
                    name = "18路",
                    startStop = "鲁迅公园",
                    endStop = "世博会博物馆",
                    source = DataSourceType.CHELAILE
                ),
                targetOrder = 5,
                targetStopId = "stop_002",
                targetStopName = "人民广场（福州路）",
                statusText = "2站 / 5分钟"
            )
        )
    )

    @BeforeTest
    fun setup() {
        main.install()
        settings = FakeSettingsRepository(defaultCity)
        favorites = FakeFavoritesRepository()
        fakeRepository = FakeRealtimeRepository(currentCity = { settings.selectedCity.value })
        fakeRepository.stopDetailResult = Result.success(listOf(sampleStop1, sampleStop2))
        controller = FakeTrackingController()
        launcher = FakeTransitCodeLauncher()
        mapNavigator = FakeExternalMapNavigator()
        trackingRepository = null
    }

    @AfterTest
    fun tearDown() {
        main.reset()
    }

    /** 真的追踪仓库（一起等进行中视图要读它）；FakeTrackingController 把命令转给它 */
    private fun TestScope.useRealTracking(): DefaultTrackingRepository {
        val repo = DefaultTrackingRepository(InMemoryTrackingSessionStore(), backgroundScope)
        trackingRepository = repo
        controller = FakeTrackingController(repo)
        return repo
    }

    private fun TestScope.newViewModel(
        realtime: RealtimeRepository = fakeRepository,
        enableAutoPolling: Boolean,
        clockMillis: (() -> Long)? = null
    ): StopDetailViewModel {
        val tracking = trackingRepository ?: useRealTracking()
        return if (clockMillis == null) {
            StopDetailViewModel(
                cityId = "034", stopId = "stop_001", initialStopName = "人民广场",
                settings = settings, favorites = favorites, realtime = realtime, userLocationStore = userLocationStore,
                trackingRepository = tracking, trackingController = controller, transitCodeLauncher = launcher, externalMapNavigator = mapNavigator,
                enableAutoPolling = enableAutoPolling
            )
        } else {
            StopDetailViewModel(
                cityId = "034", stopId = "stop_001", initialStopName = "人民广场",
                settings = settings, favorites = favorites, realtime = realtime, userLocationStore = userLocationStore,
                trackingRepository = tracking, trackingController = controller, transitCodeLauncher = launcher, externalMapNavigator = mapNavigator,
                enableAutoPolling = enableAutoPolling, clockMillis = clockMillis
            )
        }
    }

    private fun TestScope.createViewModel(): StopDetailViewModel = newViewModel(enableAutoPolling = false)

    // ================================================================ 原有用例

    @Test
    fun testInitialLoad_populatesStopsAndResolvesName() = runTest(main.dispatcher) {
        val viewModel = createViewModel()

        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(2, state.stops.size)
        assertEquals("人民广场（广东路）", state.stopName)
        assertEquals(0, state.selectedStopIndex)
        assertNull(state.errorMessage)
    }

    @Test
    fun testSelectStopIndex_updatesSelectedStop() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.selectStopIndex(1)
        assertEquals(1, viewModel.uiState.value.selectedStopIndex)
        assertEquals(listOf("18路"), viewModel.uiState.value.rows.map { it.lineName })
    }

    /**
     * 掌上公交按站名查站点：上下行混在一个 [NearbyStop] 里，但「上行 / 下行」是**每条线自己**的相对方向，
     * 不是物理方向。同一个单向站台上，738路上行、其余线路下行是正常的，绝不能据此拆成两个站台
     * （厦门「新店山前」就是 4 条线被拆成 3 + 1）。这里守住「不拆」。
     */
    @Test
    fun testMygolbsStop_keepsSinglePlatform_evenWhenLineDirectionsDiffer() = runTest(main.dispatcher) {
        fun status(lineName: String, direction: Int, endStop: String) = NearbyStopLineStatus(
            line = BusLineDirection(
                lineId = "mg:0:厦门:$lineName:${if (direction == 0) 1 else 2}",
                name = lineName,
                startStop = "起点",
                endStop = endStop,
                direction = direction,
                source = DataSourceType.MYGOLBS
            ),
            targetOrder = 3,
            targetStopId = "mg:厦门:新店山前",
            targetStopName = "新店山前",
            statusText = "3站"
        )
        fakeRepository.stopDetailResult = Result.success(
            listOf(
                NearbyStop(
                    stopId = "mg:厦门:新店山前",
                    name = "新店山前",
                    physicalStId = "mg:厦门:新店山前",
                    namesakeStId = "mg:厦门:新店山前",
                    source = DataSourceType.MYGOLBS,
                    lines = listOf(
                        status("700路", 1, "马巷"),
                        status("738路", 0, "新店"),
                        status("752路", 1, "马巷"),
                        status("754路", 1, "马巷")
                    )
                )
            )
        )
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.stops.size, "同一个站台不拆")
        assertEquals(4, state.rows.size)
        assertEquals("", state.selectedPlatformLabel)

        // 只有一个站台，换向什么也不做（不会把线路换没）
        viewModel.onEvent(StopDetailEvent.FlipPlatform)
        testScheduler.runCurrent()
        assertEquals(0, viewModel.uiState.value.selectedStopIndex)
        assertEquals(4, viewModel.uiState.value.rows.size)
    }

    /**
     * 站点页和首页「附近」必须同一套到站文字（用户原话：「叫你统一就要完全统一」）。
     *
     * 掌上公交的 CMD=105 一定会给 statusText（「1站」），CMD=104 才给分钟数。
     * 以前站点页是「状态文字优先」，于是首页写「5 分钟 · 还有 3 站」，站点页只剩「1站」。
     */
    @Test
    fun testMygolbsStop_rowShowsMinutesLikeHomePage() = runTest(main.dispatcher) {
        fakeRepository.stopDetailResult = Result.success(
            listOf(
                NearbyStop(
                    stopId = "mg:厦门:新店山前",
                    name = "新店山前",
                    physicalStId = "mg:厦门:新店山前",
                    namesakeStId = "mg:厦门:新店山前",
                    source = DataSourceType.MYGOLBS,
                    lines = listOf(
                        NearbyStopLineStatus(
                            line = BusLineDirection(
                                lineId = "mg:0:厦门:722路:1",
                                name = "722路",
                                startStop = "起点",
                                endStop = "翔安投资大厦",
                                direction = 0,
                                source = DataSourceType.MYGOLBS
                            ),
                            targetOrder = 12,
                            targetStopId = "mg:厦门:新店山前",
                            targetStopName = "新店山前",
                            statusText = "1站",
                            approachingBuses = listOf(
                                LiveBus(busId = "闽D09667D", plateOrFleetNo = "闽D09667D", order = 9, etaSeconds = 300)
                            )
                        )
                    )
                )
            )
        )
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        val row = viewModel.uiState.value.rows.single()
        assertEquals("5", row.arrival.value, "大字要用 CMD=104 的分钟数，不能退回状态文字")
        assertEquals("分钟", row.arrival.unit)
        assertEquals("还有 3 站", row.arrival.detail)
    }

    /**
     * 掌上公交一个站名真的对应马路两侧两个物理站台时（厦门「岳阳小区站」），
     * 数据源会返回两条 [NearbyStop]，各带各的站台 id 和线路——这时「换向」要能来回切。
     */
    @Test
    fun testMygolbsStop_twoPhysicalPlatforms_flipSwitchesBetweenThem() = runTest(main.dispatcher) {
        fun platform(index: Int, lineName: String, direction: Int, endStop: String) = NearbyStop(
            stopId = "mg:厦门:岳阳小区",
            name = "岳阳小区",
            physicalStId = "mg:厦门:岳阳小区#$index",
            namesakeStId = "mg:厦门:岳阳小区",
            source = DataSourceType.MYGOLBS,
            platformCount = 2,
            lines = listOf(
                NearbyStopLineStatus(
                    line = BusLineDirection(
                        lineId = "mg:0:厦门:$lineName:${if (direction == 0) 1 else 2}",
                        name = lineName,
                        startStop = "起点",
                        endStop = endStop,
                        direction = direction,
                        source = DataSourceType.MYGOLBS
                    ),
                    targetOrder = 3,
                    targetStopId = "mg:厦门:岳阳小区",
                    targetStopName = "岳阳小区",
                    statusText = "3站"
                )
            )
        )
        fakeRepository.stopDetailResult = Result.success(
            listOf(
                platform(1, "101路", 0, "会展中心"),
                platform(2, "101路", 1, "第一码头")
            )
        )
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        assertEquals(2, viewModel.uiState.value.stops.size, "两侧站台都要出来")
        assertEquals(1, viewModel.uiState.value.rows.size)

        viewModel.onEvent(StopDetailEvent.FlipPlatform)
        testScheduler.runCurrent()
        assertEquals(1, viewModel.uiState.value.selectedStopIndex, "换向切到另一个站台")

        // 再换一次回到原来的站台（两个站台来回换）
        viewModel.onEvent(StopDetailEvent.FlipPlatform)
        testScheduler.runCurrent()
        assertEquals(0, viewModel.uiState.value.selectedStopIndex)
    }

    @Test
    fun testToggleFavorite_updatesFavoriteIds() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        val targetLine = sampleStop1.lines.first()
        viewModel.toggleFavorite(sampleStop1, targetLine)
        testScheduler.runCurrent()

        val expectedFavId = "034_line_49_2"
        assertTrue(viewModel.uiState.value.favoriteIds.contains(expectedFavId))
        assertTrue(viewModel.uiState.value.rows.first().isFavorite)

        // Toggle again to remove（第 21 步起页面发事件，按行 key 找线）
        viewModel.onEvent(StopDetailEvent.ToggleFavorite(viewModel.uiState.value.rows.first().key))
        testScheduler.runCurrent()

        assertFalse(viewModel.uiState.value.favoriteIds.contains(expectedFavId))
        assertFalse(viewModel.uiState.value.rows.first().isFavorite)
    }

    // ================================================================ 收藏整个站（issue #47）

    private fun existingStation(): FavoriteStation = FavoriteStation(
        id = FavoriteStation.idOf("034", DataSourceType.CHELAILE, "人民广场（广东路）", ""),
        cityId = "034", cityName = "上海", stopName = "人民广场（广东路）", stopId = "stop_001", physicalStId = "phy_01",
        platformLabel = "往北",
        // 固定时间戳：默认值是 defaultNowMillis()，两次调用会差几毫秒，相等性断言就假失败了
        addedAtMillis = 0L
    )

    @Test
    fun stationFavorite_toggle_savesCurrentPlatformAsDefault_thenRemoves() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        assertFalse(viewModel.uiState.value.isStationFavorite)

        viewModel.onEvent(StopDetailEvent.ToggleStationFavorite)
        testScheduler.runCurrent()

        val saved = favorites.favoriteStations.value.single()
        val state = viewModel.uiState.value
        assertTrue(state.isStationFavorite)
        assertEquals("stop_001", saved.stopId)
        assertEquals("phy_01", saved.physicalStId)
        assertEquals("人民广场（广东路）", saved.stopName)
        assertEquals(state.platformLabels[0], saved.platformLabel)
        assertEquals("034", saved.cityId)
        assertEquals("上海", saved.cityName)
        assertEquals(31.23, saved.wgsLat)
        assertEquals("已收藏 人民广场（广东路） · ${state.platformLabels[0]}", viewModel.userMessages.first())
        // 刚收藏：当前站台就是默认，切站台也不问
        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()
        assertNull(viewModel.uiState.value.defaultPlatformPrompt)

        viewModel.onEvent(StopDetailEvent.ToggleStationFavorite)
        testScheduler.runCurrent()
        assertTrue(favorites.favoriteStations.value.isEmpty())
        assertFalse(viewModel.uiState.value.isStationFavorite)
    }

    @Test
    fun stationFavorite_rowStarsStillFavoriteSingleLines() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.ToggleStationFavorite)
        testScheduler.runCurrent()

        // 收藏整个站不会把每条线都标成收藏
        assertTrue(viewModel.uiState.value.rows.none { it.isFavorite })
        assertTrue(favorites.favorites.value.isEmpty())
    }

    @Test
    fun stationFavorite_switchPlatform_asksOnce_acceptUpdatesDefault() = runTest(main.dispatcher) {
        favorites = FakeFavoritesRepository(initialStations = listOf(existingStation()))
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        assertTrue(viewModel.uiState.value.isStationFavorite)
        // 刚打开、还在默认站台：不问
        assertNull(viewModel.uiState.value.defaultPlatformPrompt)

        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()
        val label = viewModel.uiState.value.platformLabels[1]
        assertEquals(label, viewModel.uiState.value.defaultPlatformPrompt)

        viewModel.onEvent(StopDetailEvent.AcceptDefaultPlatform)
        testScheduler.runCurrent()

        val updated = favorites.favoriteStations.value.single()
        assertEquals(existingStation().id, updated.id)
        assertEquals("stop_002", updated.stopId)
        assertEquals("phy_02", updated.physicalStId)
        assertEquals(label, updated.platformLabel)
        assertNull(viewModel.uiState.value.defaultPlatformPrompt)
        assertTrue(viewModel.uiState.value.isStationFavorite)

        // 同一次打开不再问
        viewModel.selectStopIndex(0)
        testScheduler.runCurrent()
        assertNull(viewModel.uiState.value.defaultPlatformPrompt)
    }

    @Test
    fun stationFavorite_dismissPrompt_keepsDefault_andDoesNotAskAgain() = runTest(main.dispatcher) {
        favorites = FakeFavoritesRepository(initialStations = listOf(existingStation()))
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()
        assertNotNull(viewModel.uiState.value.defaultPlatformPrompt)

        viewModel.onEvent(StopDetailEvent.DismissDefaultPlatformPrompt)
        testScheduler.runCurrent()
        assertNull(viewModel.uiState.value.defaultPlatformPrompt)
        assertEquals(existingStation(), favorites.favoriteStations.value.single())

        viewModel.selectStopIndex(0)
        testScheduler.runCurrent()
        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()
        assertNull(viewModel.uiState.value.defaultPlatformPrompt)
    }

    @Test
    fun openedOnAPlatform_selectsThatPlatformFirst() = runTest(main.dispatcher) {
        val viewModel = StopDetailViewModel(
            cityId = "034", stopId = "stop_002", initialStopName = "人民广场", physicalStId = "phy_02",
            settings = settings, favorites = favorites, realtime = fakeRepository, userLocationStore = userLocationStore,
            trackingRepository = useRealTracking(), trackingController = controller, transitCodeLauncher = launcher, externalMapNavigator = mapNavigator,
            enableAutoPolling = false
        )
        testScheduler.runCurrent()

        assertEquals(1, viewModel.uiState.value.selectedStopIndex)
    }

    @Test
    fun testPollingLifecycle_pauseResumeAndExplicitControl() = runTest(main.dispatcher) {
        val vmWithAutoPolling = newViewModel(enableAutoPolling = true)
        assertTrue(vmWithAutoPolling.isPollingActive)

        vmWithAutoPolling.pausePolling()
        assertFalse(vmWithAutoPolling.isPollingActive)

        vmWithAutoPolling.resumePolling()
        assertTrue(vmWithAutoPolling.isPollingActive)

        vmWithAutoPolling.setPollingActive(false)
        assertFalse(vmWithAutoPolling.isPollingActive)

        vmWithAutoPolling.setPollingActive(true)
        assertTrue(vmWithAutoPolling.isPollingActive)

        vmWithAutoPolling.pausePolling()
    }

    @Test
    fun testPollingLifecycle_disabledByDefaultInTest() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        assertFalse(viewModel.isPollingActive)

        viewModel.setPollingActive(true)
        assertTrue(viewModel.isPollingActive)

        viewModel.pausePolling()
        assertFalse(viewModel.isPollingActive)
    }

    @Test
    fun testSelectStopIndex_changedPlatform_refreshesWithThatPlatform() = runTest(main.dispatcher) {
        val repo = CountingStopRepository(fakeRepository)
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = true)
        testScheduler.runCurrent()
        assertEquals(1, repo.stopDetailPhysicalIds.size)

        // t=1s 换站台：马上按新站台请求一次
        testScheduler.advanceTimeBy(1_000L)
        testScheduler.runCurrent()
        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()
        assertEquals(listOf<String?>(null, "phy_02"), repo.stopDetailPhysicalIds)
        assertEquals(1, viewModel.uiState.value.selectedStopIndex)

        // 重新计时：原来 t=3s 的一轮推到 t=4s
        testScheduler.advanceTimeBy(2_000L)
        testScheduler.runCurrent()
        assertEquals(2, repo.stopDetailPhysicalIds.size)
        testScheduler.advanceTimeBy(1_000L)
        testScheduler.runCurrent()
        assertEquals(listOf<String?>(null, "phy_02", "phy_02"), repo.stopDetailPhysicalIds)

        // 选中同一站台不重复请求
        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()
        assertEquals(3, repo.stopDetailPhysicalIds.size)

        viewModel.pausePolling()
    }

    // ================================================================ 切站台：错跳 / 再点无响应

    @Test
    fun selectPlatform_keepsChoice_whenProviderReusesOnePhysicalId() = runTest(main.dispatcher) {
        // 车来了对同站的其他物理站台会用查询用的 id 兜底：两个站台的 physicalStId 是同一个。
        // 以前按 physicalStId 找 indexOfFirst，永远命中第一个，切到站台 2 会跳回站台 1，再点还是跳回去。
        val stops = listOf(
            platformStop("stn_1", "phys_1", "line_1", "1路"),
            platformStop("stn_2", "phys_1", "line_2", "2路")
        )
        val repo = PlatformStopRepository(fakeRepository) { stops }
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.selectedStopIndex)
        assertEquals(listOf("line_2"), state.rows.map { it.lineId })
    }

    @Test
    fun selectPlatform_keepsChoice_whenProviderGivesNoPlatformIdAtAll() = runTest(main.dispatcher) {
        // 站台没有任何 id（physicalStId / stopId 都是空）：只能按位置认，也不能退回第一个
        val stops = listOf(
            platformStop("", null, "line_1", "1路"),
            platformStop("", null, "line_2", "2路")
        )
        val repo = PlatformStopRepository(fakeRepository) { stops }
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.selectedStopIndex)
        assertEquals(listOf("line_2"), state.rows.map { it.lineId })
    }

    @Test
    fun selectPlatform_followsPlatform_whenResponseOrderChanges() = runTest(main.dispatcher) {
        // 返回顺序跟着查询参数变：查询 phys_2 时站台 2 排到第一个。
        // 站台顺序按 physicalStId 固定下来，选中项和「站台 N」的编号都不跟着数据源乱跳
        val stop1 = platformStop("stn_1", "phys_1", "line_1", "1路")
        val stop2 = platformStop("stn_2", "phys_2", "line_2", "2路")
        val repo = PlatformStopRepository(fakeRepository) { queried ->
            if (queried == "phys_2") listOf(stop2, stop1) else listOf(stop1, stop2)
        }
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.selectedStopIndex)
        assertEquals(listOf("line_2"), state.rows.map { it.lineId })
    }

    @Test
    fun selectPlatform_queriesThatPlatformInsteadOfTheOnePageOpenedOn() = runTest(main.dispatcher) {
        // 页面是从 phys_2 打开的，切到没有 physicalStId 的站台 1 时，
        // 不能拿打开页面那个 id 去查，否则查回来的是站台 2 的数据
        val stops = listOf(
            platformStop("stn_1", null, "line_1", "1路"),
            platformStop("stn_2", "phys_2", "line_2", "2路")
        )
        val repo = PlatformStopRepository(fakeRepository) { stops }
        val viewModel = StopDetailViewModel(
            cityId = "034", stopId = "stn_2", initialStopName = "人民广场", physicalStId = "phys_2",
            settings = settings, favorites = favorites, realtime = repo, userLocationStore = userLocationStore,
            trackingRepository = useRealTracking(), trackingController = controller,
            transitCodeLauncher = launcher, externalMapNavigator = mapNavigator,
            enableAutoPolling = false
        )
        testScheduler.runCurrent()
        assertEquals(1, viewModel.uiState.value.selectedStopIndex)

        viewModel.selectStopIndex(0)
        testScheduler.runCurrent()

        assertEquals(listOf("phys_2", null), repo.queriedPhysicalIds)
        assertEquals(0, viewModel.uiState.value.selectedStopIndex)
    }

    @Test
    fun testPolling_skipsWhenPreviousLoadStillInFlight() = runTest(main.dispatcher) {
        val repo = CountingStopRepository(fakeRepository)
        val gate = CompletableDeferred<Unit>()
        repo.gate = gate
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = true)
        testScheduler.runCurrent()
        assertTrue(viewModel.isLoadInFlight)

        testScheduler.advanceTimeBy(3_000L)
        testScheduler.runCurrent()
        assertEquals(1, repo.stopDetailPhysicalIds.size)

        gate.complete(Unit)
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(3_000L)
        testScheduler.runCurrent()
        assertEquals(2, repo.stopDetailPhysicalIds.size)

        viewModel.pausePolling()
    }

    @Test
    fun testScreenResume_refreshesOnlyWhenStale() = runTest(main.dispatcher) {
        var now = 0L
        val repo = CountingStopRepository(fakeRepository)
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = true, clockMillis = { now })
        testScheduler.runCurrent()

        viewModel.onScreenResumed()
        testScheduler.runCurrent()
        assertEquals(1, repo.stopDetailPhysicalIds.size)

        viewModel.onScreenPaused()
        assertFalse(viewModel.isPollingActive)

        now += 11_000L
        viewModel.onScreenResumed()
        testScheduler.runCurrent()
        assertEquals(2, repo.stopDetailPhysicalIds.size)
        assertTrue(viewModel.isPollingActive)

        viewModel.onScreenPaused()
    }

    @Test
    fun testScreenResume_noopWhenAutoPollingDisabled() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onScreenResumed()
        assertFalse(viewModel.isPollingActive)
    }

    // ================================================================ 站台名 / 行

    @Test
    fun testPlatformLabels_namedByMostCommonTerminal() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        assertEquals(listOf("往 上海体育馆", "往 世博会博物馆"), viewModel.uiState.value.platformLabels)
        assertEquals("往 上海体育馆", viewModel.uiState.value.selectedPlatformLabel)
    }

    @Test
    fun testPlatformLabels_fallBackWhenMissingOrSameName() {
        // 有站台还没拿到线路（补全失败）
        val shell = sampleStop2.copy(lines = listOf(sampleStop2.lines.first().copy(line = line("", "", ""))))
        assertEquals(listOf("站台 1", "站台 2"), platformLabels(listOf(sampleStop1, shell)))
        // 两个站台都往同一个终点
        val same = sampleStop2.copy(lines = listOf(sampleStop2.lines.first().copy(line = line("line_x", "x路", "上海体育馆"))))
        assertEquals(listOf("站台 1", "站台 2"), platformLabels(listOf(sampleStop1, same)))
        // 平局取先出现的终点
        val tie = sampleStop2.copy(
            lines = listOf(
                sampleStop2.lines.first().copy(line = line("a", "a路", "甲")),
                sampleStop2.lines.first().copy(line = line("b", "b路", "乙"))
            )
        )
        assertEquals(listOf("往 上海体育馆", "往 甲"), platformLabels(listOf(sampleStop1, tie)))
    }

    @Test
    fun testResolveSelectedIndex_byPhysicalIdStopIdAndPosition() {
        val a = platformStop("stn_1", "phys_1", "line_1", "1路")
        val b = platformStop("stn_2", "phys_2", "line_2", "2路")

        // 物理站台 id 唯一：跟着站台走，返回顺序变了也认得出（不看 previousIndex）
        assertEquals(1, resolveSelectedIndex(listOf(a, b), b, previousIndex = 0))
        assertEquals(0, resolveSelectedIndex(listOf(a, b), a, previousIndex = 1))

        // 车来了把查询用的 id 补给所有站台：用站点 id 区分，不能取第一个
        val dupA = platformStop("stn_1", "phys_1", "line_1", "1路")
        val dupB = platformStop("stn_2", "phys_1", "line_2", "2路")
        assertEquals(1, resolveSelectedIndex(listOf(dupA, dupB), dupB, previousIndex = 0))

        // 完全没有 id：保留用户点的位置
        val noId1 = platformStop("", null, "line_1", "1路")
        val noId2 = platformStop("", null, "line_2", "2路")
        assertEquals(1, resolveSelectedIndex(listOf(noId1, noId2), noId2, previousIndex = 1))

        // 认不出来时位置越界也要落在范围内
        assertEquals(1, resolveSelectedIndex(listOf(a, b), null, previousIndex = 9))
        assertEquals(0, resolveSelectedIndex(emptyList(), a, previousIndex = 3))
    }

    @Test
    fun selectPlatform_neverShowsAnotherPlatformsLines() = runTest(main.dispatcher) {
        // 服务端不管查哪个站台，返回的都是「站台1 完整、站台2 空壳」（锚在站台1）。
        // 切到站台2 时宁可空着，也不能显示站台1 的线路 —— 那正是「点了站台1 却跳到站台2」的观感来源
        val full1 = platformStop("stn_1", "phys_1", "line_1", "1路")
        val shell2 = platformStop("stn_2", "phys_2", "", "2路")
        val repo = PlatformStopRepository(fakeRepository) { listOf(full1, shell2) }
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.selectStopIndex(1)
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.selectedStopIndex)
        assertTrue(state.rows.none { it.lineId == "line_1" }, "站台2 显示成了站台1 的线路")
    }

    @Test
    fun testMergePlatforms_keepsEachPlatformsOwnLines() {
        val full1 = platformStop("stn_1", "phys_1", "line_1", "1路")
        val full2 = platformStop("stn_2", "phys_2", "line_2", "2路")
        val shell2 = platformStop("stn_2", "phys_2", "", "2路")

        // 这次只给了站台1 的完整线路，站台2 是空壳：站台2 保留上次拿到的线路，不被清空
        val merged = mergePlatforms(listOf(full1, full2), listOf(full1, shell2))
        assertEquals(listOf("line_1"), merged[0].lines.map { it.line.lineId })
        assertEquals(listOf("line_2"), merged[1].lines.map { it.line.lineId })

        // 站台2 从来没拿到过线路：就让它空着，绝不能变成站台1 的线路
        val neverHad = mergePlatforms(listOf(full1), listOf(full1, shell2))
        assertTrue(neverHad[1].lines.all { it.line.lineId.isBlank() })
    }

    @Test
    fun testStablePlatformOrder_isDeterministic() {
        val a = platformStop("stn_1", "phys_b", "line_1", "1路")
        val b = platformStop("stn_2", "phys_a", "line_2", "2路")
        assertEquals(listOf("phys_a", "phys_b"), stablePlatformOrder(listOf(a, b)).map { it.physicalStId })
        assertEquals(listOf("phys_a", "phys_b"), stablePlatformOrder(listOf(b, a)).map { it.physicalStId })

        // 有站台没有 id：排不了，保持原顺序
        val noId = platformStop("", null, "line_3", "3路")
        assertEquals(listOf("phys_b", null), stablePlatformOrder(listOf(a, noId)).map { it.physicalStId })
    }

    @Test
    fun testRows_mapArrivalHoursAndSubtitle() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals("3 条线", state.subtitle)
        val (r49, r71, rTemp) = state.rows
        // 数据源说「即将到站」但没给车：车还没停靠，显示「即将进站」（绿色），
        // 不能当一句灰字贴在右边，也不能写成「到站了」
        assertEquals("即将进站", r49.arrival.value)
        assertEquals(ArrivalTone.Go, r49.arrival.tone)
        assertEquals("", r49.hours)
        // 有来车：8 分钟 / 还有 3 站
        assertEquals("8", r71.arrival.value)
        assertEquals("分钟", r71.arrival.unit)
        assertEquals("还有 3 站", r71.arrival.detail)
        assertEquals("05:30–23:00", r71.hours)
        assertEquals("上海体育馆", r71.endStop)
        assertTrue(r71.selectable)
        // 没有 lineId 的行不能选、不能点开
        assertFalse(rTemp.selectable)
        assertEquals("暂无在途车辆", rTemp.arrival.value)
    }

    @Test
    fun testRows_inServiceFirstThenFavoritesFirstWithinEachGroup() {
        fun status(n: Int, text: String = "", bus: Boolean = false) = NearbyStopLineStatus(
            line = line("L$n", "${n}路", "终点$n"),
            targetOrder = 5,
            targetStopId = "s$n",
            targetStopName = "大站",
            statusText = text,
            approachingBuses = if (bus) listOf(LiveBus(busId = "b$n", plateOrFleetNo = "", order = 2, etaSeconds = 300)) else emptyList()
        )
        val stop = NearbyStop(
            stopId = "stop_x",
            name = "大站",
            lines = listOf(
                status(1, text = "末班已过"),
                status(2, bus = true),
                status(3, text = "暂停运营"),
                status(4, text = "等待发车"),
                status(5), // 没车没文字：算不在运营
                status(6, bus = true),
                status(7, text = "末班已过")
            )
        )
        // 收藏：一条运营中的（6 路）、一条不在运营的（7 路）
        val favorites = setOf("034_L6_5", "034_L7_5")

        val rows = rowsOf("034", stop, favorites)

        assertEquals(
            listOf("6路", "2路", "4路", "7路", "1路", "3路", "5路"),
            rows.map { it.lineName }
        )
        assertTrue(rows[0].isFavorite)
        assertTrue(rows[3].isFavorite)
    }

    @Test
    fun testRows_inServiceSortedByArrivalThenFavorite() {
        fun status(n: Int, eta: Int? = null, text: String = "") = NearbyStopLineStatus(
            line = line("L$n", "${n}路", "终点$n"),
            targetOrder = 5,
            targetStopId = "s$n",
            targetStopName = "大站",
            statusText = text,
            approachingBuses = eta?.let { listOf(LiveBus(busId = "b$n", plateOrFleetNo = "", order = 2, etaSeconds = it)) }.orEmpty()
        )
        val stop = NearbyStop(
            stopId = "stop_x",
            name = "大站",
            lines = listOf(
                status(1, eta = 1920), // 32 分钟
                status(2, text = "末班已过"),
                status(3, eta = 360), // 6 分钟
                status(4, text = "等待发车"), // 运营中但没车
                status(5, eta = 900), // 15 分钟
                status(6, eta = 360) // 6 分钟，收藏的：同样先后时排在 3 路前
            )
        )

        // 排序切换开着：运营中的按到站先后
        val rows = rowsOf("034", stop, setOf("034_L6_5"), sortByArrival = true)
        assertEquals(listOf("6路", "3路", "5路", "1路", "4路", "2路"), rows.map { it.lineName })

        // 线路名大小顺序（关着）：运营中的在前、收藏的在前，其余按线路名排
        val defaultRows = rowsOf("034", stop, setOf("034_L6_5"))
        assertEquals(listOf("6路", "1路", "3路", "4路", "5路", "2路"), defaultRows.map { it.lineName })
    }

    @Test
    fun testSortToggle_savesSettingAndReordersRows() = runTest(main.dispatcher) {
        // 49 路「即将到站」、71 路 8 分钟：测试里的设置默认关（线路名大小顺序），切到「默认顺序」后顺序不变但开关要记住
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        assertFalse(viewModel.uiState.value.sortByArrival)

        viewModel.onEvent(StopDetailEvent.SetSortByArrival(true))
        testScheduler.runCurrent()

        assertTrue(settings.sortLinesByArrival.value)
        assertTrue(viewModel.uiState.value.sortByArrival)

        // 别处（首页）切回默认，站点页跟着变
        settings.setSortLinesByArrival(false)
        testScheduler.runCurrent()
        assertFalse(viewModel.uiState.value.sortByArrival)
    }

    // ================================================================ 选线 / 收藏 / 一起等

    @Test
    fun testSelecting_unlimitedLines() = runTest(main.dispatcher) {
        val many = NearbyStop(
            stopId = "stop_001",
            name = "大站",
            physicalStId = "phy_01",
            lines = (1..12).map { i ->
                NearbyStopLineStatus(line = line("L$i", "${i}路", "终点$i"), targetOrder = i, targetStopId = "s$i", targetStopName = "大站")
            }
        )
        fakeRepository.stopDetailResult = Result.success(listOf(many))
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.StartSelecting)
        viewModel.uiState.value.rows.forEach { viewModel.onEvent(StopDetailEvent.ToggleLine(it.key)) }

        assertTrue(viewModel.uiState.value.selecting)
        assertEquals(12, viewModel.uiState.value.selectedLineKeys.size)

        // 再点一次取消勾
        viewModel.onEvent(StopDetailEvent.ToggleLine(viewModel.uiState.value.rows.first().key))
        assertEquals(11, viewModel.uiState.value.selectedLineKeys.size)
    }

    @Test
    fun testStartSelectingWith_checksThatRow() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val rows = viewModel.uiState.value.rows

        viewModel.onEvent(StopDetailEvent.StartSelectingWith(rows[0].key))
        assertTrue(viewModel.uiState.value.selecting)
        assertEquals(setOf(rows[0].key), viewModel.uiState.value.selectedLineKeys)

        // 不能选的行：只进选线模式，不勾
        viewModel.onEvent(StopDetailEvent.CancelSelecting)
        viewModel.onEvent(StopDetailEvent.StartSelectingWith(rows[2].key))
        assertTrue(viewModel.uiState.value.selecting)
        assertTrue(viewModel.uiState.value.selectedLineKeys.isEmpty())
    }

    @Test
    fun testSelecting_unselectableRowIgnored_andPlatformChangeClears() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val rows = viewModel.uiState.value.rows

        viewModel.onEvent(StopDetailEvent.StartSelecting)
        viewModel.onEvent(StopDetailEvent.ToggleLine(rows[2].key))
        assertTrue(viewModel.uiState.value.selectedLineKeys.isEmpty())

        viewModel.onEvent(StopDetailEvent.ToggleLine(rows[0].key))
        assertEquals(1, viewModel.uiState.value.selectedLineKeys.size)

        viewModel.onEvent(StopDetailEvent.SelectPlatform(1))
        testScheduler.runCurrent()
        assertTrue(viewModel.uiState.value.selecting)
        assertTrue(viewModel.uiState.value.selectedLineKeys.isEmpty())
    }

    @Test
    fun testHandleBack_exitsSelectingFirst() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        assertFalse(viewModel.handleBack())
        viewModel.onEvent(StopDetailEvent.StartSelecting)
        viewModel.onEvent(StopDetailEvent.ToggleLine(viewModel.uiState.value.rows.first().key))
        assertTrue(viewModel.handleBack())
        assertFalse(viewModel.uiState.value.selecting)
        assertTrue(viewModel.uiState.value.selectedLineKeys.isEmpty())
    }

    @Test
    fun testSaveSelectionAsRoute_savesOneLegRouteOnce() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val rows = viewModel.uiState.value.rows

        repeat(2) {
            viewModel.onEvent(StopDetailEvent.StartSelecting)
            viewModel.onEvent(StopDetailEvent.ToggleLine(rows[1].key))
            viewModel.onEvent(StopDetailEvent.ToggleLine(rows[0].key))
            viewModel.onEvent(StopDetailEvent.SaveSelectionAsRoute)
            testScheduler.runCurrent()
        }

        val route = favorites.routes.value.single()
        assertTrue(WatchTogetherRoute.isWatchRoute(route))
        assertEquals("watch_034_stop_001_line_49-line_71", route.id)
        assertEquals("人民广场（广东路） 一起等 49路、71路", route.name)
        val leg = route.legs.single()
        assertEquals("stop_001", leg.fromStopId)
        assertEquals("", leg.toStopName)
        // 按行的顺序，不按点的顺序
        assertEquals(listOf("line_49", "line_71"), leg.candidateLines.map { it.lineId })
        assertEquals(listOf(2, 6), leg.candidateLines.map { it.fromStopOrder })
        assertEquals("起点", leg.candidateLines[1].startStopName)
        assertFalse(viewModel.uiState.value.selecting)
        assertEquals("已收藏，首页点一下就能一起等", viewModel.userMessages.first())
    }

    @Test
    fun testSaveSelectionAsRoute_nothingSelected_doesNothing() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.StartSelecting)
        viewModel.onEvent(StopDetailEvent.SaveSelectionAsRoute)
        testScheduler.runCurrent()
        assertTrue(favorites.routes.value.isEmpty())
        assertTrue(viewModel.uiState.value.selecting)
    }

    @Test
    fun testStartWatching_startsWatchTogetherWithSelectedLines() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val rows = viewModel.uiState.value.rows

        viewModel.onEvent(StopDetailEvent.StartSelecting)
        viewModel.onEvent(StopDetailEvent.ToggleLine(rows[0].key))
        viewModel.onEvent(StopDetailEvent.ToggleLine(rows[1].key))
        viewModel.onEvent(StopDetailEvent.StartWatching)
        testScheduler.runCurrent()

        val target = assertIs<TrackingTarget.WatchTogether>(controller.started.single())
        assertEquals("034", target.cityId)
        assertEquals("上海", target.cityName)
        assertEquals("stop_001", target.stopId)
        assertEquals("phy_01", target.physicalStId)
        assertEquals(31.23, target.stopLat)
        assertEquals(
            listOf(
                WatchLine("line_49", "49路", 2, "上海体育馆", 0, DataSourceType.CHELAILE, "stop_001"),
                WatchLine("line_71", "71路", 6, "上海体育馆", 0, DataSourceType.CHELAILE, "stop_001_71")
            ),
            target.lines
        )
        assertFalse(viewModel.uiState.value.selecting)
        // 进行中视图接上
        assertEquals(2, viewModel.uiState.value.watch?.lineCount)
    }

    @Test
    fun testStartWatching_failure_keepsSelectingAndShowsMessage() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        controller.startResult = false

        viewModel.onEvent(StopDetailEvent.StartSelecting)
        viewModel.onEvent(StopDetailEvent.ToggleLine(viewModel.uiState.value.rows[0].key))
        viewModel.onEvent(StopDetailEvent.StartWatching)

        assertTrue(viewModel.uiState.value.selecting)
        assertEquals("没能开始一起等，请再试一次", viewModel.userMessages.first())
    }

    // ================================================================ 一起等进行中

    private fun watchHere(vararg lines: WatchLine, stopId: String = "stop_001") = TrackingTarget.WatchTogether(
        cityId = "034",
        stopId = stopId,
        stopName = "人民广场（广东路）",
        lines = lines.toList()
    )

    private val w49 = WatchLine("line_49", "49路", 2, "上海体育馆")
    private val w71 = WatchLine("line_71", "71路", 6, "上海体育馆")

    @Test
    fun testWatchInProgress_mapsWatchedLinesInArrivalOrder() = runTest(main.dispatcher) {
        val repo = useRealTracking()
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val session = assertNotNull(repo.start(watchHere(w49, w71)))
        repo.update(session.sessionId, session.generation) {
            it.copy(
                watchedLines = listOf(
                    WatchedLine(line = w71, busId = "b71", plate = "沪A·71001", stopsRemaining = 1, etaSeconds = 60, hasData = true),
                    WatchedLine(line = w49, busId = "b49", stopsRemaining = 4, etaSeconds = 600, hasData = true)
                )
            )
        }
        testScheduler.runCurrent()

        val watch = assertNotNull(viewModel.uiState.value.watch)
        assertFalse(watch.isOnBoard)
        assertEquals(2, watch.lineCount)
        assertEquals(listOf("71路", "49路"), watch.lines.map { it.lineName })
        val first = watch.lines.first()
        assertEquals("1", first.arrival.value)
        assertEquals("还有 1 站 · 沪A·71001", first.detail)
        assertEquals("上海体育馆", first.endStop)
    }

    @Test
    fun testWatchInProgress_onBoardView_andStop() = runTest(main.dispatcher) {
        val repo = useRealTracking()
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val session = assertNotNull(repo.start(watchHere(w49, w71)))
        repo.update(session.sessionId, session.generation) {
            it.copy(
                watchedLines = emptyList(),
                state = it.state.copy(legPhase = LegPhase.ON_BOARD, lineName = "71路", stopsRemaining = 5)
            )
        }
        testScheduler.runCurrent()

        val watch = assertNotNull(viewModel.uiState.value.watch)
        assertTrue(watch.isOnBoard)
        assertEquals("已上 71路", watch.boardedTitle)
        assertEquals("还有 5 站到终点", watch.boardedDetail)

        viewModel.onEvent(StopDetailEvent.StopWatching)
        testScheduler.runCurrent()
        assertEquals(1, controller.stopCount)
        assertNull(viewModel.uiState.value.watch)
    }

    @Test
    fun testWatchInProgress_otherStopNotShown() = runTest(main.dispatcher) {
        val repo = useRealTracking()
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        repo.start(watchHere(w49, stopId = "far_away"))
        testScheduler.runCurrent()

        assertNull(viewModel.uiState.value.watch)
    }

    @Test
    fun testWatchInProgress_alignsToWatchedPlatform() = runTest(main.dispatcher) {
        val repo = useRealTracking()
        repo.start(watchHere(WatchLine("line_18", "18路", 5, "世博会博物馆"), stopId = "stop_002"))
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        assertEquals(1, viewModel.uiState.value.selectedStopIndex)
        assertNotNull(viewModel.uiState.value.watch)
    }

    @Test
    fun testWatchInProgress_autoPollingSkipsRequests_resumesAfterStop() = runTest(main.dispatcher) {
        val tracking = useRealTracking()
        val repo = CountingStopRepository(fakeRepository)
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = true)
        testScheduler.runCurrent()
        tracking.start(watchHere(w49))
        testScheduler.runCurrent()

        testScheduler.advanceTimeBy(30_000L)
        testScheduler.runCurrent()
        assertEquals(1, repo.stopDetailPhysicalIds.size)

        // 下拉照样刷新
        viewModel.onEvent(StopDetailEvent.PullRefresh)
        testScheduler.runCurrent()
        assertEquals(2, repo.stopDetailPhysicalIds.size)

        // 结束一起等：马上补刷一次，之后照常轮询
        viewModel.onEvent(StopDetailEvent.StopWatching)
        testScheduler.runCurrent()
        assertEquals(3, repo.stopDetailPhysicalIds.size)
        testScheduler.advanceTimeBy(3_000L)
        testScheduler.runCurrent()
        assertEquals(4, repo.stopDetailPhysicalIds.size)

        viewModel.pausePolling()
    }

    @Test
    fun testAddLine_preselectsWatchedLines() = runTest(main.dispatcher) {
        val repo = useRealTracking()
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        repo.start(watchHere(w71))
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.AddLine)
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertTrue(state.selecting)
        assertEquals(setOf(state.rows[1].key), state.selectedLineKeys)
    }

    @Test
    fun testConfirmBoarded_forwardsToController() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.ConfirmBoarded)
        assertEquals(1, controller.boardedCount)
    }

    // ================================================================ 「上了哪辆？」

    @Test
    fun testBoardChoice_showChooseNotYetAndDismiss() = runTest(main.dispatcher) {
        val repo = useRealTracking()
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        val session = assertNotNull(repo.start(watchHere(w49, w71)))
        val choice = BoardChoice(
            options = listOf(
                BoardOption(lineId = "line_49", lineName = "49路", busId = "b49", plate = "沪A·49001"),
                BoardOption(lineId = "line_71", lineName = "71路", busId = "b71", plate = "沪A·71001")
            ),
            sinceMillis = 1_000L
        )
        repo.update(session.sessionId, session.generation) { it.copy(boardChoice = choice) }
        testScheduler.runCurrent()

        val ui = assertNotNull(viewModel.uiState.value.boardChoice)
        assertEquals("两辆车都在 人民广场（广东路）", ui.subtitle)
        assertEquals(listOf("b49", "b71"), ui.options.map { it.busId })
        assertEquals("上海体育馆", ui.options[1].endStop)

        viewModel.onEvent(StopDetailEvent.ChooseBoardedBus("b71"))
        viewModel.onEvent(StopDetailEvent.ChooseBoardedBus(null))
        assertEquals(listOf("b71", null), controller.boardChoices)

        // 划掉：这次待选不再弹；新的待选照样弹
        repo.update(repo.session.value!!.sessionId, repo.session.value!!.generation) { it.copy(boardChoice = choice) }
        testScheduler.runCurrent()
        viewModel.onEvent(StopDetailEvent.DismissBoardChoice)
        assertNull(viewModel.uiState.value.boardChoice)
        repo.update(repo.session.value!!.sessionId, repo.session.value!!.generation) { it.copy(boardChoice = choice.copy(sinceMillis = 2_000L)) }
        testScheduler.runCurrent()
        assertNotNull(viewModel.uiState.value.boardChoice)
    }

    // ================================================================ 乘车码 / 下拉刷新

    @Test
    fun testTransitCode_defaultProviderOpensDirectly() = runTest(main.dispatcher) {
        settings = FakeSettingsRepository(defaultCity, initialTransitCodeProvider = TransitCodeProvider.ALIPAY)
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.OpenTransitCode)
        assertEquals(listOf(TransitCodeProvider.ALIPAY), launcher.opened)
        assertFalse(viewModel.uiState.value.isTransitCodeSheetOpen)

        launcher.installed = emptySet()
        viewModel.onEvent(StopDetailEvent.OpenTransitCode)
        assertEquals("没能打开乘车码，请确认装了对应 App", viewModel.userMessages.first())
    }

    @Test
    fun testTransitCode_askAlwaysOpensSheet_pickSavesDefault() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.OpenTransitCode)
        assertTrue(viewModel.uiState.value.isTransitCodeSheetOpen)
        assertTrue(launcher.opened.isEmpty())

        viewModel.onEvent(StopDetailEvent.PickTransitCode(TransitCodeProvider.UNIONPAY, saveAsDefault = true))
        testScheduler.runCurrent()
        assertFalse(viewModel.uiState.value.isTransitCodeSheetOpen)
        assertEquals(listOf(TransitCodeProvider.UNIONPAY), launcher.opened)
        assertEquals(TransitCodeProvider.UNIONPAY, settings.preferredTransitCodeProvider.value)
    }

    /** 「显示乘车码按钮」开关和首页、线路页共用：关掉后站点页底栏也不画 */
    @Test
    fun testShowTransitCodeButton_followsGlobalSetting() = runTest(main.dispatcher) {
        val viewModel = createViewModel()
        testScheduler.runCurrent()
        assertTrue(viewModel.uiState.value.showTransitCodeButton)

        settings.setShowTransitCodeButton(false)
        testScheduler.runCurrent()

        assertFalse(viewModel.uiState.value.showTransitCodeButton)
    }

    @Test
    fun testPullRefresh_showsIndicatorUntilDone() = runTest(main.dispatcher) {
        val repo = CountingStopRepository(fakeRepository)
        val viewModel = newViewModel(realtime = repo, enableAutoPolling = false)
        testScheduler.runCurrent()
        val gate = CompletableDeferred<Unit>()
        repo.gate = gate

        viewModel.onEvent(StopDetailEvent.PullRefresh)
        testScheduler.runCurrent()
        assertTrue(viewModel.uiState.value.isPullRefreshing)

        gate.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(viewModel.uiState.value.isPullRefreshing)
        assertEquals(2, repo.stopDetailPhysicalIds.size)
    }

    /**
     * Issue #62：首页城市切到 A（如上海 034），从收藏夹点进 B 城市（如掌上公交玉林 cityId="" 或深圳 051）的站点时，
     * 站点查询能从已收藏站点或 mg: 站点 ID 还原出目标城市名，不会误用 A 城市或传空城市名导致查询失败。
     */
    @Test
    fun testCrossCityMygolbsStop_restoresCityNameFromStopIdOrFavorite() = runTest(main.dispatcher) {
        val repo = CountingStopRepository(fakeRepository)
        val viewModel = StopDetailViewModel(
            cityId = "",
            stopId = "mg:玉林市:文化广场",
            initialStopName = "文化广场",
            settings = settings,
            favorites = favorites,
            realtime = repo,
            userLocationStore = userLocationStore,
            trackingRepository = useRealTracking(),
            trackingController = controller,
            transitCodeLauncher = launcher,
            externalMapNavigator = mapNavigator,
            enableAutoPolling = false
        )
        testScheduler.runCurrent()

        assertEquals(1, repo.stopDetailCities.size)
        assertEquals("", repo.stopDetailCities.single().cityId)
        assertEquals("玉林市", repo.stopDetailCities.single().cityName)
    }

    // ================================================================ 外部地图导航

    @Test
    fun navigate_singleMapInstalled_opensDirectly() = runTest(main.dispatcher) {
        mapNavigator = FakeExternalMapNavigator(installed = listOf(ExternalMapApp.BAIDU))
        val viewModel = newViewModel(enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.OpenExternalMap)

        assertEquals(listOf(ExternalMapApp.BAIDU), mapNavigator.opened)
        assertNull(viewModel.uiState.value.mapChooserApps)
        assertEquals(0, mapNavigator.systemOpenCount)
    }

    @Test
    fun navigate_multipleMapsInstalled_chooserThenPick() = runTest(main.dispatcher) {
        mapNavigator = FakeExternalMapNavigator(installed = listOf(ExternalMapApp.AMAP, ExternalMapApp.TENCENT))
        val viewModel = newViewModel(enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.OpenExternalMap)
        assertEquals(listOf(ExternalMapApp.AMAP, ExternalMapApp.TENCENT), viewModel.uiState.value.mapChooserApps)
        assertTrue(mapNavigator.opened.isEmpty())

        viewModel.onEvent(StopDetailEvent.PickExternalMap(ExternalMapApp.TENCENT))
        assertEquals(listOf(ExternalMapApp.TENCENT), mapNavigator.opened)
        assertNull(viewModel.uiState.value.mapChooserApps)
    }

    @Test
    fun navigate_noMapInstalled_fallsBackToSystem() = runTest(main.dispatcher) {
        mapNavigator = FakeExternalMapNavigator(installed = emptyList())
        val viewModel = newViewModel(enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.OpenExternalMap)

        assertEquals(1, mapNavigator.systemOpenCount)
        assertTrue(mapNavigator.opened.isEmpty())
    }

    @Test
    fun navigate_noCoordinates_tellsUserAndOpensNothing() = runTest(main.dispatcher) {
        fakeRepository.stopDetailResult = Result.success(listOf(sampleStop1.copy(wgsLat = 0.0, wgsLng = 0.0)))
        val viewModel = newViewModel(enableAutoPolling = false)
        testScheduler.runCurrent()

        viewModel.onEvent(StopDetailEvent.OpenExternalMap)

        assertEquals("这个站暂时没有坐标，没法导航", viewModel.userMessages.first())
        assertTrue(mapNavigator.opened.isEmpty())
        assertEquals(0, mapNavigator.systemOpenCount)
    }
}
