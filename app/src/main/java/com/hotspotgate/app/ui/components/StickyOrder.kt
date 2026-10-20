package com.hotspotgate.app.ui.components

/**
 * 「粘滞」排序：大体按分数从高到低，但不让列表每两秒跳一次。
 *
 * 直接按实时网速排，两台都在跑的设备会因为一点抖动来回换位，想点的那行刚好跑了。
 * 这里记住上一次的顺序，只有下面那台比上面那台快出 [threshold] 倍、再多 [margin] 时才往上挪；
 * 新出现的按分数排在后面再参与比较，第一次就是普通的降序。跟 Web 后台的 useStickyOrder 同一套规则。
 */
class StickyOrder(private val threshold: Double = 1.5, private val margin: Long = 2048) {
    private var order: List<String> = emptyList()

    fun <T> sort(items: List<T>, keyOf: (T) -> String, scoreOf: (T) -> Long): List<T> {
        val byKey = items.associateBy(keyOf)
        fun score(key: String) = scoreOf(byKey.getValue(key))

        val kept = order.filter { it in byKey }
        val keptSet = kept.toHashSet()
        val fresh = byKey.keys.filter { it !in keptSet }.sortedByDescending { score(it) }
        val next = (kept + fresh).toMutableList()

        // 带滞回的插入排序：只有明显更快才越过上一位
        for (i in 1 until next.size) {
            var j = i
            while (j > 0 && score(next[j]) > score(next[j - 1]) * threshold + margin) {
                next[j] = next[j - 1].also { next[j - 1] = next[j] }
                j--
            }
        }
        order = next
        return next.map(byKey::getValue)
    }
}
