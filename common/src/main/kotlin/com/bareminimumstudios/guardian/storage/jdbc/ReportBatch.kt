package com.bareminimumstudios.guardian.storage.jdbc

import com.bareminimumstudios.guardian.domain.ActionType
import com.bareminimumstudios.guardian.domain.ItemSlotOwner
import com.bareminimumstudios.guardian.domain.auditLocation
import com.bareminimumstudios.guardian.storage.codec.ContainerChangesCodec
import com.bareminimumstudios.guardian.storage.query.BlockRollbackState
import java.security.MessageDigest
import java.sql.Connection
import java.sql.ResultSet

/** The report and its cursors commit together. No SQLite result remains open during network I/O. */
internal class ReportBatch(private val local: Connection, private val remote: Connection) {
    enum class Stream(val table: String, val key: String) {
        BLOCK("ex_block", "rowid"), ITEM("ex_container", "_rowid_")
    }

    fun initialize(engine: String = " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4") {
        remote.createStatement().use {
            it.executeUpdate("""CREATE TABLE IF NOT EXISTS guardian_progress (
                stream VARCHAR(12) PRIMARY KEY, latest BIGINT NOT NULL, sweep BIGINT NOT NULL,
                checked_ms BIGINT NOT NULL, sweep_ms BIGINT NOT NULL)$engine""")
            it.executeUpdate("""CREATE TABLE IF NOT EXISTS guardian_history (
                stream VARCHAR(12), source_id BIGINT, part INTEGER, event_uuid VARCHAR(36), event_ms BIGINT,
                actor_name TEXT, actor_uuid VARCHAR(36), action_name TEXT, rollback_state TEXT,
                owner_type TEXT, world_name TEXT, x INTEGER, y INTEGER, z INTEGER, slot_index INTEGER,
                before_id TEXT, before_count INTEGER, after_id TEXT, after_count INTEGER, row_digest BINARY(32),
                PRIMARY KEY(stream,source_id,part))$engine""")
        }
    }

    private fun rows(stream: Stream, id: Long): List<List<Any?>> {
        val sql = if (stream == Stream.BLOCK) """
            SELECT b.event_uuid,b.time,a.name,a.uuid,b.action,b.rolled_back,w.world,b.x,b.y,b.z,r.resource,t.resource
            FROM ex_block b LEFT JOIN ex_actor_map a ON a.id=b.actor
            JOIN ex_world_map w ON w.id=b.wid JOIN ex_resource_map r ON r.id=b.before_type
            JOIN ex_resource_map t ON t.id=b.after_type WHERE b.rowid=?
        """ else """
            SELECT b.transaction_uuid,b.time,a.name,a.uuid,b.interaction,j.phase,b.changes
            FROM ex_container b LEFT JOIN ex_actor_map a ON a.id=b.actor
            LEFT JOIN ex_item_rollback_claim c ON c.transaction_uuid=b.transaction_uuid
            LEFT JOIN ex_item_rollback j ON j.operation_uuid=c.operation_uuid WHERE b._rowid_=?
        """
        return local.prepareStatement(sql).use { query ->
            query.setLong(1,id)
            query.executeQuery().use { rs ->
                if (!rs.next()) emptyList() else project(stream,rs)
            }
        }
    }

    private fun project(stream: Stream, rs: ResultSet): List<List<Any?>> {
        val actor = listOf(rs.getString(1),rs.getLong(2),rs.getString(3),rs.getString(4))
        if (stream == Stream.BLOCK) return listOf(actor + listOf(
            ActionType.fromStorageCode(rs.getInt(5)).name,BlockRollbackState.fromStorageCode(rs.getInt(6)).name,
            "BLOCK",rs.getString(7),rs.getInt(8),rs.getInt(9),rs.getInt(10),null,
            rs.getString(11),null,rs.getString(12),null))
        val event = actor + listOf(rs.getString(5),rs.getString(6) ?: "UNCLAIMED")
        return ContainerChangesCodec.decode(rs.getBytes(7)).map { change ->
            val owner = change.address.owner
            val location = owner.auditLocation()
            val kind = when (owner) {
                is ItemSlotOwner.BlockContainer -> "BLOCK"
                is ItemSlotOwner.EntityContainer -> "ENTITY"
                is ItemSlotOwner.PlayerInventory -> "PLAYER"
                is ItemSlotOwner.Cursor -> "CURSOR"
                is ItemSlotOwner.CraftingGrid -> "CRAFTING"
            }
            event + listOf(kind,location?.dimension?.toString(),location?.position?.x,location?.position?.y,
                location?.position?.z,change.address.index,change.before.itemId?.toString(),change.before.count,
                change.after.itemId?.toString(),change.after.count)
        }
    }

    private fun digest(rows: List<List<Any?>>): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        for (row in rows) for (value in row) {
            val text = value?.toString()
            hash.update("${text?.length ?: -1}:".toByteArray())
            if (text != null) hash.update(text.toByteArray())
        }
        return hash.digest()
    }

    fun step(stream: Stream, limit: Int): Long {
        require(limit in 1..64)
        val name = stream.name
        val progress = remote.createStatement().use { statement ->
            statement.executeQuery("SELECT latest,sweep,sweep_ms FROM guardian_progress WHERE stream='$name'").use {
                if (it.next()) longArrayOf(it.getLong(1),it.getLong(2),it.getLong(3)) else LongArray(3)
            }
        }
        val (latest,sweep,lastSweep) = progress
        fun ids(db: Connection, sql: String) = db.createStatement().use { statement ->
            statement.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.getLong(1)) } }
        }
        fun source(after: Long, size: Int) = ids(local,
            "SELECT ${stream.key} FROM ${stream.table} WHERE ${stream.key}>$after ORDER BY ${stream.key} LIMIT $size")
        val fresh = source(latest,limit)
        // Merge local and remote keys so purged rows, VACUUM renumbering and changed claims converge.
        val size = maxOf(1,limit / 4)
        val previous = ids(remote,"SELECT source_id FROM guardian_history WHERE stream='$name' AND part=0 AND source_id>$sweep ORDER BY source_id LIMIT $size")
        val audit = (previous + source(sweep,size)).distinct().sorted().take(size)
        val changes = linkedMapOf<Long,List<List<Any?>>>()
        val fingerprints = mutableMapOf<Long,ByteArray>()
        var parts = 0
        for (id in (fresh.take(1) + audit.take(1) + fresh + audit).distinct()) {
            val event = rows(stream,id)
            changes[id] = event
            fingerprints[id] = digest(event)
            parts += event.size
            if (parts >= 512) break
        }
        val high = fresh.takeWhile { it in changes }.lastOrNull() ?: latest
        val next = if (audit.isEmpty()) 0L else audit.takeWhile { it in changes }.lastOrNull() ?: sweep
        // Only update changed events. Avoid rewriting the entire report during each sweep.
        if (changes.isNotEmpty()) {
            val keys = changes.keys.joinToString(",")
            remote.createStatement().use { statement ->
                statement.executeQuery("SELECT source_id,row_digest FROM guardian_history WHERE stream='$name' AND part=0 AND source_id IN ($keys)").use { rs ->
                    while (rs.next()) {
                        val id = rs.getLong(1)
                        if (fingerprints.getValue(id).contentEquals(rs.getBytes(2))) changes.remove(id)
                    }
                }
            }
        }
        val now = System.currentTimeMillis()
        remote.autoCommit = false
        try {
            remote.prepareStatement("DELETE FROM guardian_history WHERE stream=? AND source_id=?").use { delete ->
                remote.prepareStatement("INSERT INTO guardian_history VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { insert ->
                    changes.forEach { (id,event) ->
                        delete.setString(1,name)
                        delete.setLong(2,id)
                        delete.addBatch()
                        event.forEachIndexed { index, row ->
                            (listOf(name,id,index) + row).forEachIndexed { i,value -> insert.setObject(i+1,value) }
                            insert.setBytes(20,fingerprints.getValue(id))
                            insert.addBatch()
                        }
                    }
                    if (changes.isNotEmpty()) delete.executeBatch()
                    if (changes.values.any { it.isNotEmpty() }) insert.executeBatch()
                }
            }
            remote.createStatement().use {
                it.executeUpdate("DELETE FROM guardian_progress WHERE stream='$name'")
                it.executeUpdate("INSERT INTO guardian_progress VALUES ('$name',$high,$next,$now,${if(audit.isEmpty()) now else lastSweep})")
            }
            remote.commit()
        } catch (failure: Exception) {
            remote.rollback()
            throw failure
        }
        remote.autoCommit = true
        return (ids(local,"SELECT MAX(${stream.key}) FROM ${stream.table}").single() - high).coerceAtLeast(0)
    }
}
