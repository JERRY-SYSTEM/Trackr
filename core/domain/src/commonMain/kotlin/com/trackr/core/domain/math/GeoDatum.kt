package com.trackr.core.domain.math

/**
 * 上游数据源使用的坐标基准。
 *
 * 领域层（`NearbyStop.wgsLat`、`BusStop.wgsLat`、`LiveBus` 等）**只认 WGS-84**；
 * 各数据源在 [com.trackr.core.network.remote.common.BaseTransitApiClient] 边界处按本枚举
 * 显式互转，禁止把 GCJ-02 直接透传进模型。
 *
 * 实测依据（玉林三地标，见 `GeoDatumTest`）：掌上公交（Mygolbs）返回的 `station_lat` /
 * `station_lon` / `lat` / `lon` 全部是 GCJ-02，若当 WGS-84 使用，附近站点距离会系统性
 * 偏大 400~1000 米。
 */
enum class GeoDatum(val displayName: String) {

    /** GPS 原始坐标，领域层唯一基准 */
    WGS84("WGS-84"),

    /** 国测局 GCJ-02「火星坐标」，高德 / 腾讯 / 掌上公交等国内服务使用 */
    GCJ02("GCJ-02");

    /** 领域层 WGS-84 → 本基准（发请求前调用） */
    fun fromWgs84(lat: Double, lng: Double): Pair<Double, Double> = when (this) {
        WGS84 -> lat to lng
        GCJ02 -> CoordTransform.wgs84ToGcj02(lat, lng)
    }

    /** 本基准 → 领域层 WGS-84（解析响应后调用） */
    fun toWgs84(lat: Double, lng: Double): Pair<Double, Double> = when (this) {
        WGS84 -> lat to lng
        GCJ02 -> CoordTransform.gcj02ToWgs84(lat, lng)
    }
}
