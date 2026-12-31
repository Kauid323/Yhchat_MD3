package com.yhchat.canary.data.model

import com.google.gson.annotations.SerializedName

data class LakesideChoice(val id: String, val title: String)
data class LakesideChoicePage(val choices: List<LakesideChoice>, val hasMore: Boolean)

/** Request shape used by the Lakeside discovery feed. */
data class LakesideListRequest(
    @SerializedName("tab") val tab: Int = 0,
    @SerializedName("cursor") val cursor: String = "",
    @SerializedName("size") val size: Int = 20,
    @SerializedName("excludeCommunity") val excludeCommunity: Boolean = false,
    @SerializedName("keyword") val keyword: String? = null
)

internal data class LakesideListResponse(
    @SerializedName("code") val code: Int = 0,
    @SerializedName("data") val data: LakesidePage? = null,
    @SerializedName("msg") val message: String? = null
)

internal data class LakesideDetailRequest(@SerializedName("id") val id: String)

internal data class LakesideDetailResponse(
    @SerializedName("code") val code: Int = 0,
    @SerializedName("data") val data: LakesideCard? = null,
    @SerializedName("msg") val message: String? = null
)

data class LakesidePage(
    @SerializedName("hasMore") val hasMore: Boolean = false,
    @SerializedName("list") val list: List<LakesideCard> = emptyList(),
    @SerializedName("nextCursor") val nextCursor: String = ""
)

data class LakesideCard(
    @SerializedName("id") val id: String = "",
    @SerializedName("type") val type: Int = 0,
    @SerializedName("mine") val mine: Boolean = false,
    @SerializedName("content") val content: LakesideContent? = null,
    @SerializedName("group") val group: LakesideGroup? = null,
    @SerializedName("board") val board: LakesideBoard? = null,
    @SerializedName("source") val source: LakesideSource? = null,
    @SerializedName("publisher") val publisher: LakesidePublisher? = null,
    @SerializedName("publishTime") val publishTime: Long = 0L,
    @SerializedName("sourceId") val sourceId: String? = null
)

data class LakesideContent(
    @SerializedName("name") val name: String? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("url") val url: String? = null,
    @SerializedName("intent") val intent: Int? = null,
    @SerializedName("icon") val icon: String? = null,
    @SerializedName("banner") val banner: String? = null,
    @SerializedName("screenshots") val screenshots: List<String> = emptyList(),
    @SerializedName("groupId") val groupId: String? = null,
    @SerializedName("baId") val boardId: Long? = null,
    @SerializedName("caption") val caption: String? = null,
    @SerializedName("coverMode") val coverMode: Int? = null
)

data class LakesideGroup(
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("chatId") val chatId: String? = null,
    @SerializedName("headcount") val headcount: Int? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("nickname") val nickname: String? = null
)

data class LakesideBoard(
    @SerializedName("avatar") val avatar: String? = null,
    @SerializedName("createBy") val creatorId: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("memberNum") val memberCount: Int? = null,
    @SerializedName("postNum") val postCount: Int? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("visibleRange") val visibleRange: Int? = null
)

data class LakesideSource(
    @SerializedName("id") val id: String? = null,
    @SerializedName("baId") val boardId: Long? = null,
    @SerializedName("chatId") val chatId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("content") val content: String? = null,
    @SerializedName("contentType") val contentType: Int? = null,
    @SerializedName("createBy") val creatorId: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("avatar") val avatar: String? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("commentNum") val commentCount: Int? = null,
    @SerializedName("likeNum") val likeCount: Int? = null,
    @SerializedName("senderAvatar") val senderAvatar: String? = null,
    @SerializedName("senderId") val senderId: String? = null,
    @SerializedName("senderNickname") val senderNickname: String? = null,
    @SerializedName("headcount") val headcount: Int? = null,
    @SerializedName("memberNum") val memberCount: Int? = null,
    @SerializedName("postNum") val postCount: Int? = null,
    @SerializedName("visibleRange") val visibleRange: Int? = null
)

data class LakesidePublisher(
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null
)

internal data class LakesidePageRequest(
    @SerializedName("page") val page: Int,
    @SerializedName("size") val size: Int,
    @SerializedName("tab") val tab: Int? = null
)

internal data class LakesideSourceResponse(
    @SerializedName("code") val code: Int = 0,
    @SerializedName("msg") val message: String? = null,
    @SerializedName("data") val data: LakesideSources? = null
)

data class LakesideSources(
    @SerializedName(value = "list", alternate = ["ba", "posts"])
    val list: List<LakesideOrigin>? = null,
    @SerializedName("hasMore") val hasMore: Boolean? = null,
    @SerializedName("total") val total: Int? = null
)

data class LakesideOrigin(
    @SerializedName("id") val id: String? = null,
    @SerializedName("chatId") val chatId: String? = null,
    @SerializedName("nickname") val nickname: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("auditStatus") val auditStatus: Int? = null,
    @SerializedName("visibleRange") val visibleRange: Int? = null,
    @SerializedName("isDraft") val isDraft: Int? = null
)

// Write DTOs deliberately omit all read-only metadata and unrelated fields.
data class LakesidePublishRequest(
    @SerializedName("type") val type: Int,
    @SerializedName("content") val content: LakesidePublishContent,
    @SerializedName("sourceId") val sourceId: String? = null
)

data class LakesidePublishContent(
    @SerializedName("caption") val caption: String? = null,
    @SerializedName("coverMode") val coverMode: Int? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("introduction") val introduction: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("url") val url: String? = null,
    @SerializedName("intent") val intent: Int? = null,
    @SerializedName("icon") val icon: String? = null,
    @SerializedName("banner") val banner: String? = null,
    @SerializedName("screenshots") val screenshots: List<String>? = null,
    @SerializedName("groupId") val groupId: String? = null,
    @SerializedName("baId") val boardId: Long? = null
)

internal data class LakesidePublishResponse(
    @SerializedName("code") val code: Int = 0,
    @SerializedName("msg") val message: String? = null,
    @SerializedName("data") val data: LakesidePublishResult? = null
)

internal data class LakesidePublishResult(@SerializedName("id") val id: String? = null)
