package com.yhchat.canary.data.model

data class Contact(
    val chatId: String,
    val name: String,
    val avatarUrl: String,
    val permissionLevel: Int = 0,
    val noDisturb: Boolean = false,
    val chatType: Int = 1
)

data class ContactDirectory(
    val friends: List<Contact> = emptyList(),
    val groups: List<Contact> = emptyList(),
    val bots: List<Contact> = emptyList()
) {
    fun contains(chatId: String, chatType: Int): Boolean {
        val section = when (chatType) {
            1 -> friends
            2 -> groups
            3 -> bots
            else -> return false
        }
        return section.any { it.chatId == chatId }
    }
}
