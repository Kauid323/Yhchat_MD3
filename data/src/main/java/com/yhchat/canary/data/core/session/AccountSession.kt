package com.yhchat.canary.data.core.session

// Intentionally not a data class: generated toString() would expose credentials in logs.
internal class AccountSession(val userId: String, val token: String, val version: Long)
