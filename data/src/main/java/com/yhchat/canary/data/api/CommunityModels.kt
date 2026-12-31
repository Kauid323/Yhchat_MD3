package com.yhchat.canary.data.api

import com.google.gson.annotations.SerializedName

// ==================== 社区相关请求模型（JSON） ====================

data class RecommendPostListRequest(
    @SerializedName("size")
    val size: Int = 20,

    @SerializedName("page")
    val page: Int = 1
)

data class CollectPostListRequest(
    @SerializedName("size")
    val size: Int = 20,
    @SerializedName("page")
    val page: Int = 1
)

/**
 * 分区列表请求
 */
data class BoardListRequest(
    @SerializedName("typ")
    val typ: Int = 2,

    @SerializedName("size")
    val size: Int = 20,

    @SerializedName("page")
    val page: Int = 1
)

/**
 * 分区信息请求
 */
data class BoardInfoRequest(
    @SerializedName("id")
    val id: Int
)

data class ManageBoardRequest(
    @SerializedName("baId")
    val baId: Int,
    @SerializedName("visibleRange")
    val visibleRange: Int,
    @SerializedName("publishAuthority")
    val publishAuthority: Int
)

data class EditBoardRequest(
    @SerializedName("baId")
    val baId: Int,
    @SerializedName("name")
    val name: String,
    @SerializedName("avatar")
    val avatar: String
)

data class DeleteBoardRequest(
    @SerializedName("baId")
    val baId: Int
)

data class BaFollowerListRequest(
    @SerializedName("id")
    val id: Int,
    @SerializedName("size")
    val size: Int = 20,
    @SerializedName("page")
    val page: Int = 1,
    @SerializedName("memberName")
    val memberName: String = ""
)

data class BaManageSettingRequest(
    @SerializedName("baId")
    val baId: Int,
    @SerializedName("userId")
    val userId: String,
    @SerializedName("userLevel")
    val userLevel: Int
)

/**
 * 文章列表请求
 */
data class PostListRequest(
    @SerializedName("typ")
    val typ: Int = 1,

    @SerializedName("baId")
    val baId: Int,

    @SerializedName("size")
    val size: Int = 20,

    @SerializedName("page")
    val page: Int = 1
)

/**
 * 文章详情请求
 */
data class PostDetailRequest(
    @SerializedName("id")
    val id: Int
)

/**
 * 评论列表请求
 */
data class CommentListRequest(
    @SerializedName("postId")
    val postId: Int,

    @SerializedName("size")
    val size: Int = 10,

    @SerializedName("page")
    val page: Int = 1
)

/**
 * 楼中楼回复列表请求
 */
data class CommentReplyListRequest(
    @SerializedName("commentId")
    val commentId: Int,

    @SerializedName("size")
    val size: Int = 10,

    @SerializedName("page")
    val page: Int = 1
)

/**
 * 点赞文章请求
 */
data class LikePostRequest(
    @SerializedName("id")
    val id: Int
)

/**
 * 点赞评论请求
 */
data class LikeCommentRequest(
    @SerializedName("id")
    val id: Int // 评论ID
)

/**
 * 收藏文章请求
 */
data class CollectPostRequest(
    @SerializedName("id")
    val id: Int
)

/**
 * 打赏文章请求
 */
data class RewardPostRequest(
    @SerializedName("postId")
    val postId: Int,

    @SerializedName("amount")
    val amount: Double
)

/**
 * 评论文章请求
 */
data class CommentPostRequest(
    @SerializedName("postId")
    val postId: Int,

    @SerializedName("commentId")
    val commentId: Int = 0,

    @SerializedName("content")
    val content: String
)

/**
 * 删除评论请求
 */
data class DeleteCommentRequest(
    @SerializedName("commentId")
    val commentId: Int
)

/**
 * 创建文章请求
 */
data class CreatePostRequest(
    @SerializedName("baId")
    val baId: Int,

    @SerializedName("groupId")
    val groupId: String = "",

    @SerializedName("title")
    val title: String,

    @SerializedName("content")
    val content: String,

    @SerializedName("contentType")
    val contentType: Int  // 1-文本，2-markdown
)

/**
 * 编辑文章请求
 */
data class EditPostRequest(
    @SerializedName("postId")
    val postId: Int,

    @SerializedName("title")
    val title: String,

    @SerializedName("content")
    val content: String,

    @SerializedName("contentType")
    val contentType: Int  // 1-文本，2-markdown
)

/**
 * 删除文章请求
 */
data class DeletePostRequest(
    @SerializedName("postId")
    val postId: Int
)

data class MovePostRequest(
    @SerializedName("baId")
    val baId: Int,
    @SerializedName("id")
    val id: Int
)

data class PostStickyRequest(
    @SerializedName("postId")
    val postId: Int
)

/**
 * 搜索社区请求
 */
data class SearchRequest(
    @SerializedName("typ")
    val typ: Int = 3,

    @SerializedName("keyword")
    val keyword: String,

    @SerializedName("size")
    val size: Int = 50,

    @SerializedName("page")
    val page: Int = 1
)

/**
 * 搜索社区响应
 */
data class SearchResponse(
    @SerializedName("code")
    val code: Int,

    @SerializedName("data")
    val data: SearchData,

    @SerializedName("msg")
    val msg: String
)

/**
 * 搜索数据
 */
data class SearchData(
    @SerializedName("ba")
    val boards: List<com.yhchat.canary.data.model.CommunityBoard>? = emptyList(),

    @SerializedName("posts")
    val posts: List<com.yhchat.canary.data.model.CommunityPost>? = emptyList(),

    @SerializedName("has_more")
    val hasMore: Boolean = false
)

/**
 * 我的文章列表请求
 */
data class MyPostListRequest(
    @SerializedName("size")
    val size: Int = 20,

    @SerializedName("page")
    val page: Int = 1
)

/**
 * 关注分区请求
 */
data class FollowBoardRequest(
    @SerializedName("baId")
    val baId: Int,

    @SerializedName("followSource")
    val followSource: Int = 2
)

/**
 * 取消关注分区请求
 */
data class UnfollowBoardRequest(
    @SerializedName("baId")
    val baId: Int
)

/**
 * 屏蔽/取消屏蔽用户请求
 */
data class SetBlackListRequest(
    @SerializedName("isAdd")
    val isAdd: Int, // 0-取消屏蔽，1-屏蔽
    @SerializedName("authorId")
    val authorId: String
)

/**
 * 获取屏蔽用户列表请求
 */
data class BlackListRequest(
    @SerializedName("size")
    val size: Int = 20,
    @SerializedName("page")
    val page: Int = 1
)

/**
 * 创建分区请求
 */
data class CreateBoardRequest(
    @SerializedName("name")
    val name: String, // 分区名称
    @SerializedName("avatar")
    val avatar: String // 分区头像url
)

/**
 * 创建分区响应
 */
data class CreateBoardResponse(
    @SerializedName("code") val code: Int,
    @SerializedName("data") val data: CreateBoardData,
    @SerializedName("msg") val msg: String
)

data class CreateBoardData(
    @SerializedName("id") val id: Int // 分区id
)

/**
 * 举报文章请求
 */
data class ReportPostRequest(
    @SerializedName("typ")
    val typ: Int = 1, // 类型默认1
    @SerializedName("id")
    val id: Int, // 文章id
    @SerializedName("content")
    val content: String, // 补充说明
    @SerializedName("reason")
    val reason: String = "", // 举报原因
    @SerializedName("url")
    val url: String? = null // 举报图片url，可选
)
