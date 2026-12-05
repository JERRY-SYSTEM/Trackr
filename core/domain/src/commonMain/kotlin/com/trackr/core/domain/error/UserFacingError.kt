package com.trackr.core.domain.error

/**
 * 把异常翻译成**给用户看的一句话**。
 *
 * 以前各个 ViewModel 直接把 `ex.message` 拼进界面，断网时会显示：
 *
 * ```
 * 获取实时公交数据失败：UnknownHostException for
 * https://h5.mygolbs.com/ApiData.do: Unable to resolve host "h5.mygolbs.com":
 * No address associated with hostname
 * ```
 *
 * 这既看不懂、又泄露了内部接口地址，还容易把责任指向「这个站没有线路」（误判）。
 * 界面只该说「获取实时公交数据失败」这类话，细节留在日志里。
 *
 * 判定只看异常的类型名和文字特征（**不依赖 Ktor / OkHttp 的具体类型**，
 * 因为这一层是 commonMain，各个平台的异常类不一样）。
 */
object UserFacingError {

    /** 网络不通（断网、DNS 解析失败、连接被拒、超时） */
    fun isNetworkProblem(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 8) {
            val name = current::class.simpleName.orEmpty()
            val text = current.message.orEmpty()
            if (looksLikeNetwork(name, text)) return true
            current = current.cause
            depth++
        }
        return false
    }

    /**
     * 生成给用户看的一句话。
     *
     * @param action 正在做的事，用动词短语，如「获取实时公交数据」「获取站点信息」。
     *   拼成「获取实时公交数据失败」。传空串则只给一句通用提示。
     */
    fun message(throwable: Throwable?, action: String = ""): String {
        val prefix = if (action.isNotBlank()) "${action}失败" else "操作失败"
        return if (throwable != null && isNetworkProblem(throwable)) {
            // 断网和服务器抽风对用户是同一件事：先看网络。不写主机名、不写异常类名。
            "$prefix，请检查网络后重试"
        } else {
            "$prefix，请稍后重试"
        }
    }

    private fun looksLikeNetwork(simpleName: String, text: String): Boolean {
        val name = simpleName.lowercase()
        val body = text.lowercase()
        // 类型名：各平台的网络异常（Ktor 的 IOException、Android 的 UnknownHostException 等）
        if ("unknownhost" in name || "unresolvedaddress" in name) return true
        if ("connecttimeout" in name || "sockettimeout" in name) return true
        if ("connectexception" in name || "socketexception" in name) return true
        if ("ioexception" in name && "serial" !in name) return true
        if ("timeout" in name) return true
        // 文字特征：有些平台把网络错误包在普通异常里
        if ("unable to resolve host" in body) return true
        if ("no address associated with hostname" in body) return true
        if ("failed to connect" in body || "connection refused" in body) return true
        if ("timeout" in body || "timed out" in body) return true
        if ("network is unreachable" in body || "no route to host" in body) return true
        return false
    }
}
