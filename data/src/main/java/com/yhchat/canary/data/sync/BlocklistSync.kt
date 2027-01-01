package com.yhchat.canary.data.sync

import androidx.room.withTransaction
import com.yhchat.canary.data.core.network.YhClient
import com.yhchat.canary.data.core.session.SessionOwner
import com.yhchat.canary.data.endpoint.group.ListMessageBlocks
import com.yhchat.canary.data.endpoint.group.SetMessageBlock
import com.yhchat.canary.data.local.BlockedUser
import com.yhchat.canary.data.store.BlocklistFilter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Local writes never wait for the network. Room retains unconfirmed changes across restarts. */
@Singleton
class BlocklistSync @Inject constructor(
    private val client: YhClient,
    private val filter: BlocklistFilter,
    private val list: ListMessageBlocks,
    private val setBlock: SetMessageBlock
) {
    private val requests = Channel<SessionOwner>(Channel.CONFLATED)

    init {
        // Serialize snapshots and writes, coalescing login, socket and screen events.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (first in requests) {
                delay(300)
                val owner = requests.tryReceive().getOrNull() ?: first
                try {
                    sync(owner)
                } catch (_: CancellationException) {
                    // A cancelled request must not stop the consumer for a subsequent login.
                    ensureActive()
                } catch (_: Exception) {
                    // A closed account database or failed fetch must not disable later syncs.
                }
            }
        }
    }

    fun onLogin(userId: String) {
        client.activeOwner(userId)?.let(::request)
    }

    @Synchronized
    internal fun request(owner: SessionOwner) {
        if (owner.currentUserId() != null) requests.trySend(owner)
    }

    private suspend fun sync(owner: SessionOwner) {
        val account = owner.currentUserId() ?: return
        val remote = list(owner).getOrNull() ?: return
        val db = filter.database(account)
        val dao = db.blockedUserDao()
        val changes = db.withTransaction {
            check(owner.currentUserId() == account)
            // Read AFTER the fetch: an unblock during the request must win over its stale reply.
            val pending = dao.pendingChanges().associateBy { it.userId }
            val local = dao.getAllBlockedUsersSync().associateBy { it.userId }
            val additions = remote.mapNotNull { (id, entry) ->
                if (id in local || pending[id]?.blocked == false) return@mapNotNull null
                BlockedUser(id, entry.nickname.orEmpty(), avatarUrl = entry.avatarUrl)
            }
            if (additions.isNotEmpty()) dao.insertBlockedUsers(additions)

            // Neither side's omissions imply deletion. Only explicit local operations are sent.
            val (confirmed, outstanding) = pending.values.partition { (id, blocked) ->
                (id in remote) == blocked
            }
            for ((id, blocked) in confirmed) dao.acknowledge(id, blocked)
            check(owner.currentUserId() == account)
            outstanding
        }
        if (owner.currentUserId() != account) return
        if (remote.isNotEmpty()) filter.enableIfUnset(account)

        for ((id, blocked) in changes) {
            if (owner.currentUserId() != account) return
            if (!dao.isPending(id, blocked)) continue
            // A sender (e.g. a bot) may not be supported. Keep it local and continue the batch.
            val result = setBlock(owner, id, blocked)
            if (result.isSuccess && owner.currentUserId() == account) dao.acknowledge(id, blocked)
        }
    }
}
