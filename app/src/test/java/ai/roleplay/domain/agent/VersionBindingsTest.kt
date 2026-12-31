package ai.roleplay.domain.agent

import ai.roleplay.core.model.ConversationMode
import ai.roleplay.core.model.SpeakerType
import ai.roleplay.core.model.VersionSource
import ai.roleplay.data.db.dao.RegistryDao
import ai.roleplay.data.db.entity.AgentRunEntity
import ai.roleplay.data.db.entity.BindingEntity
import ai.roleplay.data.db.entity.RunStepEntity
import ai.roleplay.domain.repo.BranchRow
import ai.roleplay.domain.repo.ConversationRow
import ai.roleplay.domain.repo.InMemoryMessageStore
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.usecase.EditMessageUseCase
import ai.roleplay.domain.usecase.InsertDeleteUseCase
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VersionBindingsTest {
    private val store = InMemoryMessageStore().apply {
        createConversation(ConversationRow("c", "chat", ConversationMode.CHAT, "branch"))
        createBranch(BranchRow("branch", "c", "main", null, null, true))
    }
    private val runs = FakeAgentRunDao()
    private val dao = FakeRegistryDao(store, runs)
    private val registry = CitationRegistry(dao) { 10L }
    private val target = AgentReplyTarget("c", "branch", "agent", "model")
    private val insert = InsertDeleteUseCase(store)
    private val ref = "turn1websearch0"
    private val runId = "same-run-one"
    private val stepId = "same-key-one"

    private fun write(run: String, step: String, value: String): String {
        runs.upsert(AgentRunEntity(run, "c", "agent", "success", loopCount = 1))
        runs.upsertStep(RunStepEntity(step, run, "tool_call", "success"))
        val raw = """[{"kind":"url","name":"$value","uri":"https://example.test","snippet":""}]"""
        val registered = registry.register("c", run, step, "web_search", 1, raw)
        return target.append(insert, AgentReply("{$ref.name}", null, runId = run, loops = 1,
            bindingSteps = listOf(checkNotNull(registered.receipt))))
    }

    private val mid = write(runId, stepId, "first")
    private val original = store.versionsOf(mid).single()
    private val vid = original.id
    private val receipt = checkNotNull(BindingReceipt.decode(original.metadataJson))
    private val row = dao.bindings.single()
    private val reader = VersionBindings(dao) { it() }

    private fun lookup(name: String = ref, message: String = mid, version: String = vid) =
        reader.lookup("c", message, version, name)

    @Test fun oversizedRegistrationsMustNotLoadEvenWhenOwnershipMatches() {
        dao.upsertBinding(row.copy(payloadJson = "界".repeat(21_845) + "a"))
        assertTrue(lookup() is BindingLookup.Matched) // 65,536 UTF-8 bytes
        dao.upsertBinding(row.copy(payloadJson = "界".repeat(21_845) + "ab"))
        assertEquals(BindingLookup.Oversized, lookup())
        runs.steps.clear()
        assertEquals(BindingLookup.UnknownSource, lookup()) // 仍先核准来源
    }

    @Test fun sameConversationSameRefAndTimestampUseFullIdsNotCitationPrefixes() {
        val other = write("same-run-two", "same-key-two", "second")
        val otherVid = store.versionsOf(other).single().id
        assertEquals(dao.bindings[0].createdAt, dao.bindings[1].createdAt)
        repeat(2) {
            val first = lookup() as BindingLookup.Matched
            val second = lookup(message = other, version = otherVid) as BindingLookup.Matched
            assertEquals(runId, first.runId)
            assertEquals(stepId, first.step.stepId)
            assertEquals("web_search", first.step.toolName)
            fun name(hit: BindingLookup.Matched): String {
                val fields = hit.projection as BindingProjection.Ready
                return (fields.read("$ref[0].name", BindingUse.TEXT) as BindingRead.Text).value
            }
            assertEquals("first", name(first))
            assertEquals("second", name(second))
            assertFalse(first.toString().contains("first"))
            dao.bindings.reverse()
        }
    }

    @Test fun messageVersionAndConversationMustAllMatchEvenWhenMetadataIsCopied() {
        val other = write("r2", "s2", "second")
        val otherVersion = store.versionsOf(other).single()
        assertEquals(BindingLookup.UnknownSource, lookup(version = otherVersion.id))
        assertEquals(BindingLookup.UnknownSource, reader.lookup("wrong", mid, vid, ref))
        store.createVersion(otherVersion.copy(metadataJson = original.metadataJson))
        assertEquals(BindingLookup.UnknownSource, lookup(message = other, version = otherVersion.id))
        store.createVersion(original.copy(id = "copy"))
        assertEquals(BindingLookup.UnknownSource, lookup(version = "copy"))
    }

    @Test fun editAndRegenerationDoNotInheritButSwitchingBackKeepsOriginal() {
        val edit = EditMessageUseCase(store).saveEdit("c", mid, "{$ref.name}")
        assertEquals(BindingLookup.UnknownSource, lookup(version = edit.id))
        store.createVersion(original.copy(parentVersionId = "older"))
        assertEquals(BindingLookup.UnknownSource, lookup())
        store.createVersion(original.copy(source = VersionSource.USER_EDIT))
        assertEquals(BindingLookup.UnknownSource, lookup())
        store.createVersion(original)
        insert.switchVersion("c", mid, vid)
        assertTrue(lookup() is BindingLookup.Matched)
    }

    @Test fun roleAndSpeakerMustMatchTheFrozenTarget() {
        val msg = store.getMessage(mid)!!
        listOf(msg.copy(speakerType = SpeakerType.USER), msg.copy(speakerType = SpeakerType.CHARACTER),
            msg.copy(speakerId = null), msg.copy(speakerId = "other")).forEach {
            store.createMessage(it)
            assertEquals(BindingLookup.UnknownSource, lookup())
        }
    }

    @Test fun oldRunOnlyDraftAndPlainMetadataCannotAuthorizeEvenWithExactBody() {
        for (status in listOf(RunStatus.SUCCESS, RunStatus.TIMEOUT, RunStatus.CANCELLED)) {
            val meta = AgentReply("", null, status, runId, 1, receipt.steps).metadataJson()
            store.createVersion(original.copy(metadataJson = meta))
            assertEquals(BindingLookup.UnknownSource, lookup())
        }
        store.createVersion(original.copy(metadataJson = "{}", content = original.metadataJson))
        assertEquals(BindingLookup.UnknownSource, lookup())
    }

    @Test fun incompleteOrForeignRunCannotAuthorize() {
        val run = runs.getRun(runId)!!
        listOf(run.copy(agentId = "wrong"), run.copy(conversationId = null), run.copy(status = "running"),
            run.copy(status = "failed"), run.copy(loopCount = 2), run.copy(maxLoops = 0)).forEach {
            runs.upsert(it)
            assertEquals(BindingLookup.UnknownSource, lookup())
        }
        runs.runs.clear()
        assertEquals(BindingLookup.UnknownSource, lookup())
    }

    @Test fun exactSuccessfulToolStepIsRequired() {
        val step = runs.getStep(stepId)!!
        listOf(step.copy(runId = "other"), step.copy(kind = "model_call"), step.copy(status = "running"),
            step.copy(status = "failed")).forEach {
            runs.upsertStep(it)
            assertEquals(BindingLookup.UnknownSource, lookup())
        }
        runs.steps.clear()
        assertEquals(BindingLookup.UnknownSource, lookup())
    }

    @Test fun noFallbackForMissingNullForeignOrReplacedRegistration() {
        write("r2", "s2", "other")
        for (other in listOf(row.copy(conversationId = null), row.copy(runId = null), row.copy(conversationId = "c2"))) {
            dao.upsertBinding(other)
            assertEquals(BindingLookup.Missing, lookup())
        }
        for (bad in listOf(row.copy(stepId = null), row.copy(stepId = "s2"), row.copy(toolKind = "imagesearch"))) {
            dao.upsertBinding(bad)
            assertEquals(BindingLookup.UnknownSource, lookup())
        }
        dao.bindings.clear()
        dao.upsertBinding(row.copy(id = "imposter"))
        assertEquals(BindingLookup.UnknownSource, lookup())
    }

    @Test fun undeclaredEvenWhenAnotherRowExistsInSameRun() {
        registry.register("c", runId, "step2", "image_search", 2, row.payloadJson)
        listOf("turn2imagesearch0", "$ref.name", "", "turn1websearch00").forEach {
            assertEquals(BindingLookup.Undeclared, lookup(it))
        }
        dao.deleteBindingsOfConversation("c")
        assertEquals(BindingLookup.Missing, lookup())
    }

    @Test fun noToolSuccessDeclaresNothingAndIsNotTheSameAsAnUnknownOldVersion() {
        runs.upsert(AgentRunEntity("plain", "c", "agent", "success"))
        val other = target.append(insert, AgentReply("完成", null, runId = "plain"))
        assertEquals(BindingLookup.Undeclared, lookup(message = other, version = store.versionsOf(other).single().id))
        val noRun = target.append(insert, AgentReply("纯生成", null))
        assertEquals(BindingLookup.UnknownSource, lookup(message = noRun, version = store.versionsOf(noRun).single().id))
    }

    @Test fun ambiguousBeforeStepCheckRegardlessOfOrderAndTime() {
        val duplicate = row.copy(id = "other", stepId = null)
        for (time in listOf(0L, row.createdAt, Long.MAX_VALUE)) {
            dao.upsertBinding(duplicate.copy(createdAt = time))
            assertEquals(BindingLookup.Ambiguous, lookup())
            dao.bindings.reverse()
            assertEquals(BindingLookup.Ambiguous, lookup())
        }
    }

    @Test fun ordinalAndToolNameCanCollideEvenInsideOneReceipt() {
        val pair = listOf(BindingStep(1, "2web_search", "s1"), BindingStep(12, "web_search", "s2"))
        assertEquals(pair.first().refName, pair.last().refName)
        store.createVersion(original.copy(metadataJson = receipt.copy(steps = pair).encode()!!))
        assertEquals(BindingLookup.Ambiguous, lookup(pair.first().refName))
    }

    @Test fun oneSnapshotAndLoadFailureAreDistinctFromAbsenceAndCancellation() {
        var snapshots = 0
        val broken = object : RegistryDao by dao {
            override fun bindingCandidateIds(cid: String, runId: String, refName: String): List<String> = error("storage")
        }
        val reader = VersionBindings(broken) { read -> snapshots++; read() }
        assertEquals(BindingLookup.LoadFailure, reader.lookup("c", mid, vid, ref))
        assertEquals(1, snapshots)
        val cancellation = CancellationException("stop")
        assertSame(cancellation, assertThrows(CancellationException::class.java) {
            VersionBindings(dao) { throw cancellation }.lookup("c", mid, vid, ref)
        })
        assertEquals(BindingLookup.LoadFailure, VersionBindings(dao) { error("db") }.lookup("c", mid, vid, ref))
    }

    @Test fun failedRegistrationCannotCreateAReceipt() {
        val broken = object : RegistryDao by dao {
            override fun upsertBinding(entity: BindingEntity): Unit = error("storage")
        }
        val result = CitationRegistry(broken).register("c", runId, "next", "web_search", 2, row.payloadJson)
        assertEquals(1, result.citations)
        assertEquals(0, result.bindings)
        assertNull(result.receipt)
    }

    @Test fun schemaThreeMetadataStringRoundTripPreservesReceiptOnlyAsData() {
        val exported = JSONObject().put("metadataJson", original.metadataJson).toString()
        assertEquals(receipt, BindingReceipt.decode(JSONObject(exported).getString("metadataJson")))
        val raw = original.metadataJson
        listOf(raw + "suffix", raw.dropLast(1), raw.replace("\"success\"", "\"timeout\""),
            raw.replace("\"toolLoops\":1", "\"toolLoops\":\"1\""), raw.replace("{", "{\"runId\":\"wrong\","),
            raw.replace("web_search", "web_search\\t"), raw.replace("web_search", "[bad]"),
            "{\"bindingV1\":" + "[".repeat(7000) + "]".repeat(7000) + "}", raw + "a".repeat(16_384),
        ).forEach { assertNull(BindingReceipt.decode(it)) }
    }

    @Test fun receiptLimitsRejectPartialListsWithoutBlockingTheReply() {
        val steps = (1..64).map { BindingStep(it, "web_search", "s$it") }
        val max = receipt.copy(agentId = "char:role", characterId = "role", steps = steps)
        assertEquals(max, BindingReceipt.decode(max.encode()!!))
        assertNull(max.copy(steps = steps.reversed()).encode())
        assertNull(max.copy(steps = listOf(steps.first(), steps.first().copy(ordinal = 2))).encode())
        assertNull(max.copy(loops = 0).encode())
        assertNull(max.copy(agentId = "").encode())
        val tooMany = steps + BindingStep(65, "web_search", "s65")
        val id = target.append(insert, AgentReply("保存", null, runId = runId, loops = 1, bindingSteps = tooMany))
        val version = store.versionsOf(id).single()
        assertEquals("保存", version.content)
        assertNull(BindingReceipt.decode(version.metadataJson))
    }
}
