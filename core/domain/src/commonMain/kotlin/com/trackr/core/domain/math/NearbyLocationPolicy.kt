package com.trackr.core.domain.math

import kotlin.math.roundToLong

/**
 * 附近站点查询时**对外**暴露的定位精度。
 *
 * 背景（issue #71）：首页开着「自动刷新定位」时每 5 秒向第三方公交服务发一次附近站查询，请求参数里带经纬度。
 * 精确 GPS 坐标足以定位到具体楼栋，而「附近有哪些站」本身只需要百米级精度。把坐标在出网前
 * 收敛到网格，可以显著降低位置暴露，又不影响功能。
 *
 * **只在出网参数上生效**：本地算距离、排序仍然用调用方给的精确坐标（见
 * `BaseTransitApiClient.nearbyQueryLatLng`），所以站点的距离数字和先后顺序不受影响。
 */
enum class NearbyLocationPolicy {

    /** 原样发送精确坐标（用户显式选择「允许精确定位」时） */
    PRECISE,

    /**
     * 收敛到约 110 米的经纬网格（3 位小数）。
     *
     * 默认档：站间距离普遍 300~800 米，110 米网格不会漏站；而单次请求已经无法定位到具体楼栋。
     */
    NEIGHBORHOOD,

    /**
     * 只发当前城市中心点（调用方给不出中心点时退化为 [NEIGHBORHOOD]）。
     *
     * 适合「只看本城有哪些线路」这类完全不需要位置的场景。
     * **暂未放进设置界面**：ApiClient 这一层拿不到城市中心点，放出来会是个名不副实的选项
     * （见 `MeScreen` 的 `LOCATION_POLICY_CHOICES`）。
     */
    CITY_CENTER;

    /**
     * 按本策略收敛一次坐标。[cityCenter] 仅 [CITY_CENTER] 用到，需为 WGS-84。
     *
     * 无效坐标（≤0，即「没有定位」）原样返回，不做任何捏造。
     */
    fun converge(
        lat: Double,
        lng: Double,
        cityCenter: Pair<Double, Double>? = null
    ): Pair<Double, Double> {
        if (lat <= 0.0 || lng <= 0.0) return lat to lng
        return when (this) {
            PRECISE -> lat to lng
            NEIGHBORHOOD -> snapToGrid(lat, lng)
            CITY_CENTER -> {
                val center = cityCenter
                if (center != null && center.first > 0.0 && center.second > 0.0) {
                    center.first to center.second
                } else {
                    snapToGrid(lat, lng)
                }
            }
        }
    }

    companion object {
        /** 默认档：收敛到百米网格。设置里没存过、或存了个认不出的值都按它 */
        val DEFAULT = NEIGHBORHOOD

        /** 网格精度：小数点后位数。3 位 ≈ 110 米 */
        const val GRID_DECIMALS = 3

        /** 从持久化的名字读回来（`name`）；null 或认不出时按 [DEFAULT] */
        fun fromName(raw: String?): NearbyLocationPolicy =
            entries.firstOrNull { it.name == raw } ?: DEFAULT

        private const val GRID_SCALE = 1_000.0

        /** 把坐标吸附到网格中心，同一个格子内的所有位置收敛成同一个点 */
        fun snapToGrid(lat: Double, lng: Double): Pair<Double, Double> =
            roundToScale(lat) to roundToScale(lng)

        private fun roundToScale(value: Double): Double =
            (value * GRID_SCALE).roundToLong() / GRID_SCALE
    }
}
