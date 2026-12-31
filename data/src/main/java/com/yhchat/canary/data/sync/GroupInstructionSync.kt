package com.yhchat.canary.data.sync

import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.endpoint.group.GetGroupInstructionList
import com.yhchat.canary.data.endpoint.group.ListGroupBots
import com.yhchat.canary.data.model.Instruction
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class GroupInstructionSync @Inject constructor(
    private val client: YhClient,
    private val bots: ListGroupBots,
    private val permissions: GetGroupInstructionList
) {
    private val version = client.sessionVersion()

    suspend fun load(groupId: String): Result<List<Instruction>> = coroutineScope {
        val pendingDetails = async { bots.instructions(groupId) }
        val rules = permissions(groupId)
        val details = pendingDetails.await()
        // Partial results are useful only if both requests belong to the same login.
        if (client.sessionVersion() != version) {
            return@coroutineScope Result.failure(IllegalStateException("当前账号已切换，请重新打开页面"))
        }
        val merged = rules.getOrNull().orEmpty().associateByTo(linkedMapOf()) { it.id }
        for (item in details.getOrNull().orEmpty()) {
            merged[item.id] = item.copy(auth = merged[item.id]?.auth ?: item.auth)
        }
        val failure = details.exceptionOrNull() ?: rules.exceptionOrNull()
        if (merged.isEmpty() && failure != null) Result.failure(failure)
        else Result.success(merged.values.sortedBy { it.sort })
    }
}
