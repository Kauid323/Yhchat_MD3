package com.yhchat.canary.ui.conversation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.yhchat.canary.data.model.Conversation
import com.yhchat.canary.ui.components.rememberBooleanPreference
import com.yhchat.canary.ui.components.rememberStringPreference

internal enum class ConversationRule(val id: String, val label: String) {
    MENTION("mention", "@消息"), NORMAL("normal", "普通消息"), MUTED("muted", "免打扰消息"), TIME("time", "时间")
}

internal data class ConversationSort(
    val enabled: Boolean,
    val order: List<ConversationRule>,
    val disabled: Set<String>
) {
    companion object {
        const val PREFS = "display_settings"
        const val PIN_DRAG = "pin_drag_enabled"
        const val ENABLED = "conversation_sort_enabled"
        const val ORDER = "conversation_sort_order"
        const val DISABLED = "conversation_sort_disabled"
    }
}

@Composable
internal fun rememberPinDragEnabled() =
    rememberBooleanPreference(ConversationSort.PREFS, ConversationSort.PIN_DRAG, false)

@Composable
internal fun rememberConversationSort(): ConversationSort {
    val enabled by rememberBooleanPreference(ConversationSort.PREFS, ConversationSort.ENABLED, false)
    val order by rememberStringPreference(ConversationSort.PREFS, ConversationSort.ORDER, "")
    val disabled by rememberStringPreference(ConversationSort.PREFS, ConversationSort.DISABLED, "")
    return remember(enabled, order, disabled) {
        val rules = ConversationRule.entries.associateBy { it.id }
        val saved = order.split(',').mapNotNull(rules::get)
        ConversationSort(enabled, (saved + rules.values).distinct(), disabled.split(',').intersect(rules.keys))
    }
}

@Composable
internal fun rememberSortedConversations(conversations: List<Conversation>): List<Conversation> {
    val settings = rememberConversationSort()
    return remember(conversations, settings) {
        if (!settings.enabled) return@remember conversations
        val active = settings.order.filterNot { it.id in settings.disabled }
        if (active.isEmpty()) return@remember conversations
        val mentions = ConversationRule.MENTION in active
        fun category(item: Conversation): ConversationRule? = when {
            mentions && item.at > 0 -> ConversationRule.MENTION
            item.unreadMessage <= 0 -> null
            item.doNotDisturb == 1 -> ConversationRule.MUTED
            else -> ConversationRule.NORMAL
        }
        // A mention is a category of its own even when its chat is muted. Stable ties keep the incoming order.
        conversations.sortedWith { a, b ->
            val left = category(a)
            val right = category(b)
            for (rule in active) {
                val comparison = if (rule == ConversationRule.TIME) {
                    b.timestampMs.compareTo(a.timestampMs)
                } else {
                    (right == rule).compareTo(left == rule)
                }
                if (comparison != 0) return@sortedWith comparison
            }
            0
        }
    }
}
