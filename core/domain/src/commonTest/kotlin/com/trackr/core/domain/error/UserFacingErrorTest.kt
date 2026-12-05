package com.trackr.core.domain.error

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 界面上的错误文案：只说人话，不把异常类名、主机名、堆栈漏给用户。
 *
 * 之前断网时线路页显示：
 * ```
 * 获取实时公交数据失败：UnknownHostException for
 * https://h5.mygolbs.com/ApiData.do: Unable to resolve host "h5.mygolbs.com":
 * No address associated with hostname
 * ```
 */
class UserFacingErrorTest {

    /** 断网时最常见的那个异常（Android 上是这个类型名，这里用同名类模拟） */
    private class UnknownHostException(message: String) : Exception(message)

    private class SocketTimeoutException(message: String) : Exception(message)

    @Test
    fun offline_saysCheckNetwork_withoutTechnicalDetails() {
        val offline = UnknownHostException(
            "UnknownHostException for https://h5.mygolbs.com/ApiData.do: " +
                "Unable to resolve host \"h5.mygolbs.com\": No address associated with hostname"
        )

        val text = UserFacingError.message(offline, action = "获取实时公交数据")

        assertEquals("获取实时公交数据失败，请检查网络后重试", text)
        // 这几点是最要紧的：不能让用户看到内部细节
        assertFalse(text.contains("mygolbs"), "不该出现接口地址")
        assertFalse(text.contains("http"), "不该出现 http")
        assertFalse(text.contains("Exception"), "不该出现异常类名")
        assertFalse(text.contains("hostname"), "不该出现 DNS 细节")
    }

    @Test
    fun timeout_alsoCountsAsNetworkProblem() {
        val timeout = SocketTimeoutException("timeout")
        assertTrue(UserFacingError.isNetworkProblem(timeout))
        assertTrue(
            UserFacingError.message(timeout, action = "获取站点信息").contains("检查网络")
        )
    }

    @Test
    fun wrappedNetworkError_isDetectedThroughCauseChain() {
        // 真实链路里网络异常常被包一层（例如 provider 再包一次），要能顺着 cause 找到
        val wrapped = IllegalStateException("request failed", UnknownHostException("No address associated with hostname"))
        assertTrue(UserFacingError.isNetworkProblem(wrapped))
    }

    @Test
    fun nonNetworkError_saysTryLater() {
        val boom = IllegalStateException("数据库中某字段为空")
        val text = UserFacingError.message(boom, action = "获取实时公交数据")

        assertEquals("获取实时公交数据失败，请稍后重试", text)
        assertFalse(text.contains("网络"), "非网络错误不该让用户去查网络")
        assertFalse(text.contains("字段"), "原始异常信息不该出现在界面")
    }

    @Test
    fun nullThrowable_stillGivesSomethingReadable() {
        assertEquals("获取站点信息失败，请稍后重试", UserFacingError.message(null, action = "获取站点信息"))
    }
}
