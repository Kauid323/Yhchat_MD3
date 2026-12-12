package com.yhchat.canary.ui.chat

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.yhchat.canary.ui.components.rememberStringPreference
import org.json.JSONObject

const val DefaultBlurMapSource = "float blurMap(float2 uv, float time) {\n    return 0.5 + 0.5 * sin(6.283185 * uv.y + time);\n}"

data class ChatBlurMap(
    val mode: String = "legacy",
    val start: Float = 0f,
    val end: Float = 1f,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val source: String = DefaultBlurMapSource,
    val angle: Float = 0f
)

private fun mapPreference(target: String) = "chat_progressive_map_$target"

@Composable
fun rememberChatBlurMap(target: String): ChatBlurMap {
    val stored by rememberStringPreference("layout_settings", mapPreference(target), "")
    return remember(stored) {
        if (stored.isEmpty()) ChatBlurMap() else runCatching {
            val json = JSONObject(stored)
            fun fraction(key: String, fallback: Float) = json.optDouble(key, fallback.toDouble())
                .toFloat().chatEffectFraction(fallback)
            ChatBlurMap(
                mode = json.optString("mode").takeIf { it in setOf("linear", "vertical", "horizontal", "radial", "shader") } ?: "legacy",
                start = fraction("start", 0f), end = fraction("end", 1f),
                centerX = fraction("centerX", 0.5f), centerY = fraction("centerY", 0.5f),
                source = json.optString("source", DefaultBlurMapSource),
                angle = fraction("turn", 0f) * 360f
            )
        }.getOrDefault(ChatBlurMap())
    }
}

fun saveChatBlurMap(context: Context, target: String, map: ChatBlurMap) {
    val json = JSONObject().put("mode", map.mode).put("source", map.source)
        .put("turn", (map.angle / 360f).toDouble())
        .put("start", map.start.toDouble()).put("end", map.end.toDouble())
        .put("centerX", map.centerX.toDouble()).put("centerY", map.centerY.toDouble())
    context.getSharedPreferences("layout_settings", Context.MODE_PRIVATE).edit()
        .putString(mapPreference(target), json.toString()).apply()
}
