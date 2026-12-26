package com.bareminimumstudios.guardian.storage.jdbc

import com.bareminimumstudios.guardian.domain.*
import com.bareminimumstudios.guardian.storage.jdbc.ReportBatch.Stream
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.Connection
import java.util.UUID
import kotlin.test.*

class ReportBatchTest {
    private val port = System.getenv("GUARDIAN_CI_PORT")?.toInt()

    private fun openReport(): Connection {
        if (port == null) return DriverManager.getConnection("jdbc:sqlite::memory:")
        // Dedicated disposable workflow service only. Never read production credentials.
        return DriverManager.getConnection("jdbc:mariadb://127.0.0.1:$port/guardian_ci?allowPublicKeyRetrieval=true",
            "guardian_ci","ephemeral-test")
    }

    @Test fun restartsAfterFailedCommitAndConvergesAfterPurge() {
        val path = Files.createTempDirectory("report test").resolve("db.sqlite")
        val world = ResourceId.parse("minecraft:overworld")
        val pos = BlockPosition(3,4,5)
        val actor = ActorIdentity.Player(UUID.randomUUID(),"Tester")
        val coal = ResourceId.parse("minecraft:coal")
        val slot = ItemSlotAddress(ItemSlotOwner.BlockContainer(world,pos),0)
        val item = ItemStackSnapshot(coal,5,BinaryPayload.of(byteArrayOf(42)))
        SqliteStorageBackend(path).use { db ->
            db.open()
            db.append(listOf(BlockChangeSnapshot(100,actor,world,pos,BlockStateSnapshot(coal),
                BlockStateSnapshot(ResourceId.parse("minecraft:air")),ChangeCause.PLAYER,ActionType.BLOCK_BREAK)))
            db.append(listOf(ContainerAuditEntry(ContainerTransactionSnapshot(UUID.randomUUID(),101,actor,0,
                ContainerAction.PICKUP,listOf(ItemSlotChange(slot,item,ItemStackSnapshot.EMPTY))))))
        }
        DriverManager.getConnection("jdbc:sqlite:${path.toUri().toASCIIString()}?mode=ro").use { local ->
            openReport().use { remote ->
                val batch = ReportBatch(local,remote)
                if (port == null) batch.initialize("") else batch.initialize()
                fun scalar(expression: String) = remote.createStatement().use {
                    it.executeQuery("SELECT $expression").use { result -> check(result.next()); result.getString(1) }
                }
                remote.createStatement().execute(if (port == null)
                    "CREATE TRIGGER fail BEFORE INSERT ON guardian_progress BEGIN SELECT RAISE(ABORT,'test'); END"
                    else "ALTER TABLE guardian_progress ADD CHECK (latest < 1)")
                assertFails { batch.step(Stream.BLOCK,1) }
                assertEquals("0",scalar("COUNT(*) FROM guardian_history"))
                remote.autoCommit = true
                if (port == null) remote.createStatement().execute("DROP TRIGGER fail")
                else {
                    remote.createStatement().execute("DROP TABLE guardian_progress")
                    batch.initialize()
                }
                repeat(3) {
                    if (port == null) Stream.entries.forEach { ReportBatch(local,remote).step(it,1) }
                    else openReport().use { fresh -> Stream.entries.forEach { ReportBatch(local,fresh).step(it,1) } }
                }
                assertEquals("2",scalar("COUNT(*) FROM guardian_history"))
                assertEquals("5",scalar("before_count FROM guardian_history WHERE stream='ITEM'"))
                assertEquals("minecraft:coal",scalar("before_id FROM guardian_history WHERE stream='BLOCK'"))
                assertFails { local.createStatement().execute("DELETE FROM ex_block") }
                DriverManager.getConnection("jdbc:sqlite:$path").use {
                    it.createStatement().execute("UPDATE ex_block SET rolled_back=1")
                    it.createStatement().execute("DELETE FROM ex_container")
                }
                repeat(3) { Stream.entries.forEach { batch.step(it,1) } }
                assertEquals("1",scalar("COUNT(*) FROM guardian_history"))
                assertEquals("ROLLED_BACK",scalar("rollback_state FROM guardian_history"))
            }
        }
    }
}
