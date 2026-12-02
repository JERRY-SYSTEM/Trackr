package com.trackr.core.domain.sort

/**
 * 线路名按「大小」排：数字段按数值比，字母不区分大小写，其余按字符编码。
 *
 * 直接 `sortedBy { it }` 会把「10路」排到「2路」前面（逐字符比较），站上线路一多就乱。
 * 这里按自然顺序比：`1路 < 2路 < 10路 < 325 < B737 < K105 < M194`。
 */
object LineNameOrder : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val aStart = i
                while (i < a.length && a[i].isDigit()) i++
                val bStart = j
                while (j < b.length && b[j].isDigit()) j++
                val diff = compareNumber(a, aStart, i, b, bStart, j)
                if (diff != 0) return diff
            } else {
                val diff = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (diff != 0) return diff
                i++
                j++
            }
        }
        // 前缀相同，长的那个更大（"1" < "1路"）
        return (a.length - i) - (b.length - j)
    }

    /** 比两段数字的大小，先掐掉前导零，再比位数、逐位比，避免转成 Long 溢出 */
    private fun compareNumber(
        a: String, aStart: Int, aEnd: Int,
        b: String, bStart: Int, bEnd: Int
    ): Int {
        var as0 = aStart
        while (as0 < aEnd - 1 && a[as0] == '0') as0++
        var bs0 = bStart
        while (bs0 < bEnd - 1 && b[bs0] == '0') bs0++

        val aLen = aEnd - as0
        val bLen = bEnd - bs0
        if (aLen != bLen) return aLen - bLen
        for (k in 0 until aLen) {
            val diff = a[as0 + k] - b[bs0 + k]
            if (diff != 0) return diff
        }
        return 0
    }
}
