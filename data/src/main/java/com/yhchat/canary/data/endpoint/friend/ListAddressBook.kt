package com.yhchat.canary.data.endpoint.friend

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.network.protobufBody
import com.yhchat.canary.data.core.network.requireSuccess
import com.yhchat.canary.data.core.session.AccountSession
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.model.Contact
import com.yhchat.canary.data.model.ContactDirectory
import com.yhchat.canary.proto.yh.AddressBookRequest
import com.yhchat.canary.proto.yh.AddressBookResponse
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import javax.inject.Inject

class ListAddressBook @Inject constructor(private val client: YhClient) {
    internal interface Api {
        @POST("v1/friend/address-book-list")
        suspend fun call(@Tag session: AccountSession, @Body body: RequestBody): Response<ResponseBody>
    }

    private val api = client.endpoint(Api::class.java)

    suspend operator fun invoke(owner: SessionOwner, forGroupInvite: Boolean = false): Result<ContactDirectory> =
        client.protobuf(owner, { session ->
            // No hash: an unchanged partial response must not look like an empty address book.
            api.call(session, AddressBookRequest.getDefaultInstance().protobufBody())
        }, AddressBookResponse.parser()) { response ->
            requireSuccess(response.header.codeValue, response.header.message, "获取通讯录失败")
            val friends = mutableListOf<Contact>()
            val groups = mutableListOf<Contact>()
            val bots = mutableListOf<Contact>()
            response.listList.forEach { section ->
                val type = section.chatTypeValue
                val resolvedType = when {
                    type in 1..3 -> type
                    section.title == "用户" || section.title == "好友" -> 1
                    section.title == "我加入的群聊" || section.title == "群聊" -> 2
                    section.title == "机器人" -> 3
                    else -> return@forEach
                }
                val contacts = section.listList.mapNotNull { item ->
                    if (forGroupInvite && resolvedType == 3 && item.typ == 1L) return@mapNotNull null
                    Contact(
                        chatId = item.id,
                        name = item.name.ifBlank { item.nickname },
                        avatarUrl = item.avatarUrl,
                        permissionLevel = item.isMine.toInt(),
                        noDisturb = item.noNotify != 0L,
                        chatType = resolvedType
                    )
                }
                when (resolvedType) {
                    1 -> friends += contacts
                    2 -> groups += contacts
                    3 -> bots += contacts
                    else -> Unit
                }
            }
            ContactDirectory(friends, groups, bots)
        }
}
