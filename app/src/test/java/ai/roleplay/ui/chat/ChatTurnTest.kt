package ai.roleplay.ui.chat

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.data.db.entity.AgentEntity
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatTurnTest {
    private val gate = ChatTurnGate()
    private val events = mutableListOf<String>()

    private fun CoroutineScope.start(block: suspend CoroutineScope.() -> Unit) = gate.tryLaunch(
        this, onFailure = { events += "error:${it.message}" }, onFinish = { events += "finish" }, block = block,
    )

    @Test fun occupyBeforeFirstSuspensionAndRejectRatherThanQueue() = runTest {
        val resolve = CompletableDeferred<Unit>()
        assertTrue(start {
            events += "capture"
            resolve.await()
            events += "model"
        })
        assertEquals(listOf("capture"), events)
        assertFalse(start { events += "duplicate" })
        resolve.complete(Unit)
        runCurrent()
        assertEquals(listOf("capture", "model", "finish"), events)
        assertTrue(start { events += "next" })
        assertEquals(listOf("next", "finish"), events.takeLast(2))
    }

    @Test fun stopDuringInitializationWaitsForFinallyBeforeAllowingNextTurn() = runTest {
        val closed = CompletableDeferred<Unit>()
        start {
            try {
                events += "opening"
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { closed.await(); events += "closed" }
            }
        }
        gate.stop()
        runCurrent()
        assertFalse(start { events += "too early" })
        closed.complete(Unit)
        runCurrent()
        assertEquals(listOf("opening", "closed", "finish"), events)
        assertTrue(start { events += "again" })
    }

    @Test fun stopDuringAcceptedSendKeepsLocalWriteButDoesNotStartNetwork() = runTest {
        val insert = CompletableDeferred<Unit>()
        start {
            acceptLocalSend(onStored = { events += "saved" }) { insert.await() }
            events += "network"
        }
        gate.stop()
        assertFalse(start { events += "duplicate" })
        insert.complete(Unit)
        runCurrent()
        assertEquals(listOf("saved", "finish"), events)
    }

    @Test fun failedWriteNeitherAcknowledgesNorGeneratesFromOldHistory() = runTest {
        start {
            acceptLocalSend<Unit>(onStored = { events += "clear" }) { error("database unavailable") }
            events += "network"
        }
        assertEquals(listOf("error:消息未保存，请检查内容后重新发送。", "finish"), events)
        assertTrue(start { events += "retry" })
    }

    @Test fun agentOverrideMustNotSendAutoTitleToDifferentConfiguration() {
        val ctx = GenerationContext(ConversationRow("c", "chat", ConversationMode.CHAT, "b", modelConfigId = "chat"))
        val a = AgentEntity("a", "A", null, "custom", modelConfigId = "private")
        assertFalse(GenerationRoute.Bound(a).allowsTitle(ctx))
        assertTrue(GenerationRoute.Bound(a.copy(modelConfigId = "chat")).allowsTitle(ctx))
        assertTrue(GenerationRoute.Bound(a.copy(modelConfigId = null)).allowsTitle(ctx))
        assertFalse(GenerationRoute.Plain.allowsTitle(GenerationContext(ctx.conversation.copy(modelConfigId = null))))
    }

    @Test fun stopBridgesProviderOnceAndCancellationIOExceptionIsNotAnError() = runTest {
        start {
            gate.cancelCall = { events += "cancel" }
            try { awaitCancellation() } finally { throw IOException("Canceled") }
        }
        gate.stop(); gate.stop()
        runCurrent()
        assertEquals(listOf("cancel", "finish"), events)
        assertNull(gate.cancelCall)
        start { throw IOException("Canceled") }
        assertEquals(listOf("error:Canceled", "finish"), events.takeLast(2))
    }

    @Test fun providerFailureAndEarlyReturnBothReleaseTheGate() = runTest {
        val resolve = CompletableDeferred<Unit>()
        start { resolve.await(); error("provider") }
        resolve.complete(Unit)
        runCurrent()
        assertEquals(listOf("error:provider", "finish"), events)
        assertTrue(start { return@start })
        assertTrue(start { events += "ok" })
        assertEquals(listOf("finish", "ok", "finish"), events.takeLast(3))
    }

    @Test fun childCompletionAndCancelledScopeCannotLeaveOrStealOwnership() = runTest {
        val release = CompletableDeferred<Unit>()
        start { launch { release.await(); events += "flushed" } }
        assertFalse(start { events += "overlap" })
        release.complete(Unit)
        runCurrent()
        assertEquals(listOf("flushed", "finish"), events)
        val dead = CoroutineScope(coroutineContext + kotlinx.coroutines.Job()).also { it.cancel() }
        assertFalse(dead.start { events += "dead" })
        assertTrue(start { events += "ok" })
    }

    @Test fun pendingBindingAndSendCannotOvertakeAndRouteUsesCapturedRow() = runTest {
        val store = InMemoryMessageStore()
        store.createConversation(ConversationRow("c", "chat", ConversationMode.CHAT, "b"))
        val write = CompletableDeferred<Unit>()
        start { write.await(); store.setConversationAgentId("c", "a") }
        assertFalse(start { events += "sent before bind" })
        write.complete(Unit)
        runCurrent()
        val ctx = GenerationContext.capture(store, "c")!!
        store.setConversationAgentId("c", "later")
        val agent = AgentEntity("a", "A", null, "custom", modelConfigId = null)
        assertTrue(start {
            assertEquals(GenerationRoute.Bound(agent), routeGeneration(ctx) { id ->
                assertEquals("a", id)
                agent
            })
        })
        assertEquals(listOf("finish", "finish"), events)
    }

    @Test fun deletedAgentFallsBackAndOtherModesNeverLookUpBindings() {
        val row = ConversationRow("c", "chat", ConversationMode.CHAT, "b", settingsJson = """{"agentId":"gone"}""")
        assertEquals(GenerationRoute.Plain, routeGeneration(GenerationContext(row)) { null })
        for (mode in ConversationMode.entries - ConversationMode.CHAT) {
            val expected = if (mode == ConversationMode.GROUP || mode == ConversationMode.ARENA) {
                GenerationRoute.Group
            } else GenerationRoute.Plain
            assertEquals(expected, routeGeneration(GenerationContext(row.copy(mode = mode))) { error("lookup") })
        }
        for (json in listOf("{}", "broken", """{"agentId":null}""", """{"agentId":42}""", """{"agentId":" "}""")) {
            val ctx = GenerationContext(row.copy(settingsJson = json))
            assertEquals(GenerationRoute.Plain, routeGeneration(ctx) { error("lookup") })
        }
    }
}
