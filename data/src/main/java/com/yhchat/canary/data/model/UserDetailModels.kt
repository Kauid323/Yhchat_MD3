package com.yhchat.canary.data.model

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * 用户详情信息
 */
data class UserDetail(
    val id: String,
    val name: String,
    val nameId: Long,
    val avatarUrl: String,
    val avatarId: Long,
    val medalList: List<MedalInfo>,
    val registerTime: String,
    val banTime: Long,
    val onlineDay: Int,
    val continuousOnlineDay: Int,
    val isVip: Int,
    val vipExpiredTime: Long,
    val remarkInfo: RemarkInfo? = null,
    val profileInfo: ProfileInfo? = null,
    val ipGeo: String = ""
)

/**
 * 勋章信息
 */
data class MedalInfo(
    val id: Long,
    val name: String,
    val sort: Long
)

/**
 * 备注信息
 */
data class RemarkInfo(
    val remarkName: String,
    val phoneNumber: String,
    val extraRemark: String,
    val extraRemarks: List<RemarkExtraEntry> = emptyList()
)

data class RemarkExtraEntry(
    val key: String,
    val value: String
)

object RemarkInfoJsonAdapter {
    private val gson = Gson()
    private val listType = object : TypeToken<List<RemarkExtraEntry>>() {}.type

    fun parse(extra: String): List<RemarkExtraEntry> {
        if (extra.isBlank()) return emptyList()
        return try {
            gson.fromJson<List<RemarkExtraEntry>>(extra, listType)
                ?.filter { it.key.isNotBlank() || it.value.isNotBlank() }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encode(entries: List<RemarkExtraEntry>): String {
        if (entries.isEmpty()) return ""
        return gson.toJson(entries)
    }
}

/**
 * 个人资料信息
 */
data class ProfileInfo(
    val lastActiveTime: String,
    val introduction: String,
    val gender: Int, // 1-男，2-女，3-其他
    val birthday: Long,
    val province: String,
    val city: String,
    val district: String
)
