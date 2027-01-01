package com.yhchat.canary.data.sync

/** Each topping call moves one sticky record to the front, leaving the rest in order. */
internal data class PinOrder(val target: List<Int>, val requests: List<Int>) {
    companion object {
        fun move(ids: List<Int>, from: Int, to: Int): PinOrder {
            require(from in ids.indices && to in ids.indices)
            if (from == to) return PinOrder(ids, emptyList())
            val target = ids.toMutableList().apply { add(to, removeAt(from)) }
            // 前移：先顶被拖项，再还原它前面的会话。后移：仅顶排在它前面的会话。
            // 剩下的后缀在原列表中相对顺序已正确，无需请求。
            val prefixSize = if (from > to) to + 1 else to
            return PinOrder(target, target.take(prefixSize).asReversed())
        }
    }
}
