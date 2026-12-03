package com.trackr.core.network.provider.mygolbs

import com.trackr.core.domain.math.RouteProjectionMath
import com.trackr.core.model.BusLineDetail
import com.trackr.core.model.BusLineDirection
import com.trackr.core.model.DataSourceType
import com.trackr.core.model.LineTimetable
import com.trackr.core.model.NearbyStop
import com.trackr.core.model.TransitCity
import com.trackr.core.model.TransitSearchResult
import com.trackr.core.model.isPureSubwayStation
import com.trackr.core.network.provider.BaseTransitProvider
import com.trackr.core.network.provider.model.LineDetailRequest
import com.trackr.core.network.provider.model.StopDetailRequest
import com.trackr.core.network.remote.mygolbs.MygolbsApiClient
import com.trackr.core.network.remote.mygolbs.MygolbsIds
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * 掌上公交（Mygolbs）数据源 Provider
 * 内聚 mg: 协议识别、站名清洗、并发检索、站点坐标/距离补齐与发车时刻表
 */
class MygolbsTransitProvider(
    private val mygolbsClient: MygolbsApiClient
) : BaseTransitProvider() {

    override val sourceType: DataSourceType = DataSourceType.MYGOLBS

    override fun ownsId(id: String): Boolean = MygolbsIds.isMygolbsId(id)

    /** 站点接口只给「x 站」文字，不带给车辆站序，一起等要按线路补查 */
    override fun stopDetailIncludesBuses(): Boolean = false

    override suspend fun loadSupportedCities(): List<TransitCity> {
        return mygolbsClient.getCities().map { (name, code) ->
            TransitCity(
                cityId = "",
                cityName = name,
                mygolbsCityCode = code
            )
        }
    }

    override suspend fun resolveCityByLocation(wgsLat: Double, wgsLng: Double): String? {
        return mygolbsClient.reverseGeocodeCityName(wgsLat, wgsLng)
    }

    override suspend fun search(
        city: TransitCity,
        keyword: String,
        userLat: Double?,
        userLng: Double?
    ): TransitSearchResult = coroutineScope {
        val linesDeferred = async {
            runCatching {
                mygolbsClient.searchLines(
                    cityCode = city.mygolbsCityCode.orEmpty(),
                    cityName = city.cityName,
                    keyword = keyword
                )
            }.getOrDefault(emptyList())
        }

        val stopsDeferred = async {
            runCatching {
                mygolbsClient.searchStops(
                    cityName = city.cityName,
                    keyword = keyword
                )
            }.getOrDefault(emptyList())
        }

        // 车来了搜索会给站点距离，掌上公交以前不给；搜索结果右侧的距离因此只有车来了能显示
        val stops = stopsDeferred.await().map { stop ->
            withDistance(stop, userLat, userLng)
        }
        TransitSearchResult(
            keyword = keyword,
            lines = linesDeferred.await(),
            stops = stops
        )
    }

    override suspend fun getNearbyStops(
        city: TransitCity,
        wgsLat: Double,
        wgsLng: Double,
        limit: Int
    ): List<NearbyStop> {
        // 掌上公交按站名查站，一个站名把上下行混在一起、没有站台 id。
        // 首页要一次查十几个站，按站台拆开得给每个站补查好几条线的站表，代价不成比例，
        // 所以这里不写 platformCount：首页不显示「N 个同名站台」。
        // 站台级的拆分放在站点详情页（那里本来就要加载站表，见 MygolbsApiClient.getStopPlatforms）。
        return mygolbsClient.getNearbyStops(city.cityName, wgsLat, wgsLng, limit)
    }

    override suspend fun getStopDetail(
        city: TransitCity,
        request: StopDetailRequest
    ): List<NearbyStop> {
        val rawName = request.stopName
            ?: MygolbsIds.stopNameOf(request.stopId)
            ?: MygolbsIds.stopNameOf(request.physicalStId)
            ?: MygolbsIds.stopNameOf(request.namesakeStId)
            ?: ""

        val cleanName = MygolbsIds.cleanStationName(rawName)
        if (cleanName.isBlank()) {
            return emptyList()
        }

        // 同名站可能对应两个物理站台（马路两侧各一个），这里按坐标把它们分开返回：
        // 站点页的「换向」就是在这些站台之间切换。
        val platforms = runCatching {
            mygolbsClient.getStopPlatforms(city.cityName, cleanName)
        }.getOrNull()

        if (platforms.isNullOrEmpty() || platforms.all { it.isPureSubwayStation }) {
            return emptyList()
        }

        // 掌上公交的站点接口不带站点坐标；站台拆分后每个站台有自己的坐标，
        // 拆不出坐标时才用调用方传进来的（以前这里返回 0,0，页面会显示到几内亚湾的「上万公里」）。
        return platforms.map { stop ->
            val stationLat = stop.wgsLat.takeIf { it > 0.0 } ?: request.stationLat?.takeIf { it > 0.0 } ?: 0.0
            val stationLng = stop.wgsLng.takeIf { it > 0.0 } ?: request.stationLng?.takeIf { it > 0.0 } ?: 0.0
            stop.copy(
                wgsLat = stationLat,
                wgsLng = stationLng,
                distanceMeters = RouteProjectionMath.resolveDistanceMeters(
                    serverDistance = stop.distanceMeters,
                    userLat = request.userLat,
                    userLng = request.userLng,
                    stationLat = stationLat,
                    stationLng = stationLng
                )
            )
        }
    }

    override suspend fun getLineDetail(
        city: TransitCity,
        request: LineDetailRequest
    ): BusLineDetail {
        return mygolbsClient.getLineDetail(request.lineId, request.targetOrder)
    }

    override suspend fun getTimetable(
        city: TransitCity,
        line: BusLineDirection,
        atTimeHHMM: String?
    ): LineTimetable {
        return mygolbsClient.getTimetable(
            cityCode = city.mygolbsCityCode.orEmpty(),
            cityName = city.cityName,
            line = line,
            atTimeHHMM = atTimeHHMM
        )
    }

    private fun withDistance(stop: NearbyStop, userLat: Double?, userLng: Double?): NearbyStop {
        val distance = RouteProjectionMath.resolveDistanceMeters(
            serverDistance = stop.distanceMeters,
            userLat = userLat,
            userLng = userLng,
            stationLat = stop.wgsLat,
            stationLng = stop.wgsLng
        )
        return if (distance == stop.distanceMeters) stop else stop.copy(distanceMeters = distance)
    }
}
