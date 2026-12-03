package com.trackr.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 「这个城市能用哪些数据源」以及「这一次用哪个」的规则。
 *
 * 关键点：默认数据源不支持某个城市时只做**城市级**临时换源，[EngineMode] 本身不改，
 * 所以从县级城市回到地级市后仍然是用户选的那家。
 */
class EngineSupportTest {

    private val shanghai = TransitCity(cityId = "034", cityName = "上海")

    /** 三家都有的地级市 */
    private val shenzhen = TransitCity(cityId = "051", cityName = "深圳", mygolbsCityCode = "440300")

    /** 只有掌上公交的县级市（如北流） */
    private val beiliu = TransitCity(cityId = "", cityName = "北流", mygolbsCityCode = "450981")

    /** 只有初心的县（如范县） */
    private val fanxian = TransitCity(cityId = "", cityName = "范县", lenzServerIp = "10.0.0.2", lenzServerPort = 8619)

    @Test
    fun supportedModes_followsCityCodesInPriorityOrder() {
        assertEquals(listOf(EngineMode.CHELAILE), shanghai.supportedEngineModes())
        assertEquals(listOf(EngineMode.CHELAILE, EngineMode.MYGOLBS), shenzhen.supportedEngineModes())
        assertEquals(listOf(EngineMode.MYGOLBS), beiliu.supportedEngineModes())
        assertEquals(listOf(EngineMode.LENZ), fanxian.supportedEngineModes())
    }

    @Test
    fun effectiveMode_keepsPreferred_whenCitySupportsIt() {
        assertEquals(EngineMode.MYGOLBS, shenzhen.effectiveEngineMode(EngineMode.MYGOLBS))
        assertEquals(EngineMode.CHELAILE, shenzhen.effectiveEngineMode(EngineMode.CHELAILE))
    }

    @Test
    fun effectiveMode_borrowsFirstSupported_whenPreferredUnsupported() {
        // 默认来乐数据，人在只有初心的县 → 这一次用初心
        assertEquals(EngineMode.LENZ, fanxian.effectiveEngineMode(EngineMode.CHELAILE))
        // 默认初心，人在只有掌上公交的北流 → 这一次用掌上公交
        assertEquals(EngineMode.MYGOLBS, beiliu.effectiveEngineMode(EngineMode.LENZ))
        // 默认来乐数据（用户在范县那趟没被改掉），回到上海继续用来乐数据
        assertEquals(EngineMode.CHELAILE, shanghai.effectiveEngineMode(EngineMode.CHELAILE))
    }

    @Test
    fun effectiveMode_fallsBackToPreferred_whenNoSourceSupportsCity() {
        // 编码全缺（构造兜底城市时会出现）：不改默认，让请求照常发出、按失败处理
        val unknown = TransitCity(cityId = "", cityName = "未知")
        assertEquals(emptyList(), unknown.supportedEngineModes())
        assertEquals(EngineMode.MYGOLBS, unknown.effectiveEngineMode(EngineMode.MYGOLBS))
    }
}
