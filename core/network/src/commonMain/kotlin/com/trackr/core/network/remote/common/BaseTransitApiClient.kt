package com.trackr.core.network.remote.common

import com.trackr.core.domain.math.GeoDatum
import com.trackr.core.domain.math.NearbyLocationPolicy
import com.trackr.core.domain.math.RouteProjectionMath
import com.trackr.core.model.sanitizePlateOrFleetNo
import com.trackr.core.network.json.JSONObject
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException

/**
 * 实时公交 API 客户端抽象基类。
 * 封装 Ktor 请求、响应转 JSON、纯地铁站点过滤、测距与车牌清洗等通用算法。
 */
abstract class BaseTransitApiClient(
    protected val httpClient: HttpClient,
    /**
     * 附近站出网坐标的收敛策略（issue #71 隐私门控）。由 DI 传同一个实例给所有客户端，
     * 用户在设置里改档位后下一次请求立刻生效；不传时按默认档（百米网格）。
     */
    private val nearbyLocationGate: NearbyLocationGate? = null
) {

    /** 一次请求的结果：状态码 + 响应文本 + 去掉 query 的地址（只用于异常信息） */
    protected class TextResponse(val code: Int, val body: String, val safeUrl: String) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    /**
     * 上游返回的站点 / 车辆坐标所用的坐标基准。子类按数据源实际情况覆盖。
     *
     * 领域层只认 WGS-84：发请求前用 [outboundLatLng] 换成本基准，解析响应后用
     * [inboundLatLng] 换回 WGS-84。**新增数据源时必须先确认这一点**，写错的代价是
     * 附近站点距离系统性偏差几百米（掌上公交就踩过这个坑）。
     */
    protected open val stationDatum: GeoDatum = GeoDatum.WGS84

    /** 领域层 WGS-84 入参 → 上游要求的坐标系（拼进请求参数前调用） */
    protected fun outboundLatLng(wgsLat: Double, wgsLng: Double): Pair<Double, Double> =
        stationDatum.fromWgs84(wgsLat, wgsLng)

    /** 上游返回坐标 → 领域层 WGS-84（填进模型前调用）。无效坐标（≤0）原样返回 */
    protected fun inboundLatLng(rawLat: Double, rawLng: Double): Pair<Double, Double> {
        if (rawLat <= 0.0 || rawLng <= 0.0) return rawLat to rawLng
        return stationDatum.toWgs84(rawLat, rawLng)
    }

    /**
     * 附近站查询对外暴露的定位精度（隐私门控，见 issue #71）。默认收敛到约 110 米网格，
     * 用户可在「我的 → 出行 → 位置精度」里改成精确或仅城市中心（经 [NearbyLocationGate] 传进来）。
     *
     * **只影响发出去的参数**：本地的距离计算、排序仍用调用方传入的精确坐标，所以站点距离数字与先后顺序不受影响。
     */
    protected val nearbyLocationPolicy: NearbyLocationPolicy
        get() = nearbyLocationGate?.current ?: NearbyLocationPolicy.DEFAULT

    /** 附近站查询要发出去的坐标：按 [nearbyLocationPolicy] 收敛 */
    protected fun nearbyQueryLatLng(wgsLat: Double, wgsLng: Double): Pair<Double, Double> =
        nearbyLocationPolicy.converge(wgsLat, wgsLng)

    /**
     * 发一次请求并读出响应文本。协程取消时底层请求一起取消（Ktor 自带）。
     *
     * 网络层抛出的异常（超时、连不上等）统一换成只带 scheme + host + path 的 [IOException]：
     * Ktor 的超时异常消息里带完整 URL，会把 key 等 query 参数写进日志。
     */
    protected open suspend fun executeHttpCall(block: HttpRequestBuilder.() -> Unit): TextResponse {
        val builder = HttpRequestBuilder().apply(block)
        val target = safeUrl(builder.url.build())
        return try {
            val response = httpClient.request(builder)
            TextResponse(response.status.value, response.bodyAsText(), target)
        } catch (ce: CancellationException) {
            // 自己被取消：照常往上抛；别处来的取消（如引擎内部超时）按网络错误处理
            currentCoroutineContext().ensureActive()
            throw IOException("HTTP request cancelled for $target")
        } catch (e: Exception) {
            throw NetworkErrors.sanitize(e, target)
        }
    }

    /**
     * 统一读取 response body、校验状态码并安全解析为 [JSONObject]。
     * 异常信息只带 scheme + host + path，不带 query（避免把 key 等敏感参数写进日志）。
     */
    protected open suspend fun executeJson(block: HttpRequestBuilder.() -> Unit): JSONObject {
        val response = executeHttpCall(block)
        return withContext(Dispatchers.IO) {
            val target = response.safeUrl
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} error for $target")
            }
            val bodyStr = response.body.ifBlank { throw IOException("Empty response body from $target") }
            try {
                JSONObject(bodyStr)
            } catch (e: Exception) {
                throw IOException("Malformed JSON response from $target: ${e.message}", e)
            }
        }
    }

    /**
     * 去掉 query / fragment / 用户信息后的 URL，仅用于异常与日志
     */
    protected fun safeUrl(url: Url): String = NetworkErrors.safeUrl(url)

    /**
     * 统一识别站点名称是否代表纯地铁站（如包含“（地铁站）”、“(地铁站)”、“（M）”、“(M)”等特征）。
     */
    protected open fun isSubwayStationName(stationName: String): Boolean {
        val trimmed = stationName.trim()
        return trimmed.endsWith("（M）", ignoreCase = true) ||
                trimmed.endsWith("(M)", ignoreCase = true) ||
                trimmed.contains("（地铁站）") ||
                trimmed.contains("(地铁站)")
    }

    /**
     * 统一清洗地铁相关后缀。
     */
    protected open fun cleanSubwaySuffix(stationName: String): String {
        return stationName.trim()
            .removeSuffix("（地铁站）")
            .removeSuffix("(地铁站)")
            .removeSuffix("（M）")
            .removeSuffix("(M)")
            .trim()
    }

    /**
     * 统一服务端距离优先、无则自动通过 [RouteProjectionMath.calculateDistanceMeters] 补全的计算逻辑。
     */
    protected open fun resolveDistance(
        serverDistance: Int?,
        userLat: Double?,
        userLng: Double?,
        stationLat: Double,
        stationLng: Double
    ): Int? = RouteProjectionMath.resolveDistanceMeters(
        serverDistance = serverDistance,
        userLat = userLat,
        userLng = userLng,
        stationLat = stationLat,
        stationLng = stationLng
    )

    /**
     * 统一清洗车牌号与自编号，去除机器哈希与无效数据。
     */
    protected open fun sanitizeBusPlate(raw: String?): String {
        return sanitizePlateOrFleetNo(raw)
    }
}
