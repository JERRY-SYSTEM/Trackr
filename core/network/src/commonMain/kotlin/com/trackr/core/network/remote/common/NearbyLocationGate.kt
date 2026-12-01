package com.trackr.core.network.remote.common

import com.trackr.core.domain.math.NearbyLocationPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 附近站出网坐标的收敛策略（issue #71 隐私门控）的**运行时**载体。
 *
 * 为什么需要它：策略是用户设置（`SettingsRepository.nearbyLocationPolicy`），而 ApiClient 是启动时
 * 建好的单例。要么让 ApiClient 依赖 SettingsRepository —— 那是循环依赖（设置仓库本身要经数据源 → Provider
 * → ApiClient 才建得起来）；要么每次改设置重建客户端。所以两边都只依赖这个小对象：
 *
 * - 设置仓库：构造时把存下来的档位灌进来，用户改设置时更新它；
 * - ApiClient：每次发请求时读它，**下一次请求立刻生效**，不用重建客户端。
 *
 * 只影响发出去的参数；本地算距离、排序仍用精确坐标（见 `BaseTransitApiClient.nearbyQueryLatLng`）。
 */
class NearbyLocationGate(initial: NearbyLocationPolicy = NearbyLocationPolicy.DEFAULT) {

    private val _policy = MutableStateFlow(initial)

    /** 当前档位，可订阅（设置页跟着它刷新） */
    val policy: StateFlow<NearbyLocationPolicy> = _policy.asStateFlow()

    /** 当前档位，给发请求时同步读（热路径，不用订阅） */
    val current: NearbyLocationPolicy
        get() = _policy.value

    fun update(policy: NearbyLocationPolicy) {
        _policy.value = policy
    }
}
