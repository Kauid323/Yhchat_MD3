package com.yhchat.canary.data.model

import com.google.gson.annotations.SerializedName

internal data class GroupTagListRequest(
    @SerializedName("groupId") val groupId: String,
    @SerializedName("size") val size: Int = 50,
    @SerializedName("page") val page: Int = 1,
    @SerializedName("tag") val tag: String = ""
)

internal data class GroupTagListResponse(
    @SerializedName("code") val code: Int,
    @SerializedName("data") val data: GroupTagListData?,
    @SerializedName("msg") val msg: String
)

internal data class GroupTagListData(@SerializedName("list") val list: List<GroupTag>)

data class GroupTag(
    @SerializedName("id") val id: Long,
    @SerializedName("groupId") val groupId: String,
    @SerializedName("tag") val tag: String,
    @SerializedName("color") val color: String,
    @SerializedName("desc") val desc: String = "",
    @SerializedName("sort") val sort: Int = 0,
    @SerializedName("delFlag") val delFlag: Int = 0,
    @SerializedName("createTime") val createTime: Long = 0
)

internal data class CreateGroupTagRequest(
    @SerializedName("groupId") val groupId: String,
    @SerializedName("tag") val tag: String,
    @SerializedName("color") val color: String,
    @SerializedName("desc") val desc: String = "",
    @SerializedName("sort") val sort: Int = 0
)

internal data class EditGroupTagRequest(
    @SerializedName("id") val id: Long,
    @SerializedName("groupId") val groupId: String,
    @SerializedName("tag") val tag: String,
    @SerializedName("color") val color: String,
    @SerializedName("desc") val desc: String = "",
    @SerializedName("sort") val sort: Int = 0
)

internal data class DeleteGroupTagRequest(@SerializedName("id") val id: Long)

internal data class SortGroupTagRequest(
    @SerializedName("sort") val sort: String,
    @SerializedName("groupId") val groupId: String
)

internal data class SortGroupTagItem(
    @SerializedName("groupId") val groupId: String,
    @SerializedName("tagId") val tagId: String,
    @SerializedName("sort") val sort: String
)

internal data class RelateUserTagRequest(
    @SerializedName("userId") val userId: String,
    @SerializedName("tagGroupId") val tagGroupId: Long
)

data class TagMembersData(val members: List<GroupMemberInfo>, val total: Long)
