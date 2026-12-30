package ai.roleplay.ui.components.rendering

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class PngExportTest {
    private val gate = PngGate()
    private val saved = PngResult.Saved("output")

    @Test fun duplicateRequestsNeverQueueOrStealAnotherSlot() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val owner = async { gate.run { entered.complete(Unit); release.await(); saved } }
        entered.await()
        repeat(10) { assertEquals(PngResult.Busy, gate.run { error("must not run") }) }
        release.complete(Unit)
        assertEquals(saved, owner.await())
        assertEquals(saved, gate.run { saved })
    }

    @Test fun backgroundKeepsAllocationWorkAndReleaseOffCaller() = runBlocking {
        val caller = Thread.currentThread()
        val steps = mutableListOf<Thread>()
        val result = gate.run {
            backgroundPng { check ->
                check()
                val allocated = Thread.currentThread().also { steps.add(it) }
                withOwnedImage(allocated, { steps.add(Thread.currentThread()) }) {
                    steps.add(Thread.currentThread()); saved
                }
            }
        }
        assertEquals(saved, result)
        assertEquals(3, steps.size)
        assertTrue(steps.all { it !== caller && it === steps.first() })
        assertSame(caller, Thread.currentThread())
    }

    @Test fun exceptionsDoNotLeakSlotOrAllocatedImage() = runBlocking {
        for (failure in listOf(IOException(), IllegalStateException(), OutOfMemoryError("simulated"))) {
            var released = 0
            val result = gate.run {
                backgroundPng { withOwnedImage(1, { released++ }) { throw failure } }
            }
            assertEquals(if (failure is OutOfMemoryError) PngResult.TooLarge else PngResult.Failed, result)
            assertEquals(1, released)
            assertEquals(saved, gate.run { saved })
        }
    }

    @Test fun cancelDoesNotFreeSlotUntilNativeWorkAndReleaseFinish() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val unblock = CountDownLatch(1)
        var released = 0
        var notified = false
        var published = false
        val owner = launch {
            gate.run {
                backgroundPng { checkpoint ->
                    withOwnedImage(1, { released++ }) {
                        entered.complete(Unit)
                        assertTrue(unblock.await(10, TimeUnit.SECONDS))
                        checkpoint()
                        published = true
                        saved
                    }
                }
            }
            notified = true
        }
        withTimeout(10_000) { entered.await() }
        try {
            owner.cancel()
            assertEquals(PngResult.Busy, gate.run { error("cancelled work still owns its bitmap") })
            assertEquals(0, released)
        } finally {
            unblock.countDown()
        }
        owner.join()
        assertFalse(published)
        assertFalse(notified)
        assertEquals(1, released)
        assertEquals(saved, gate.run { saved })
    }

    @Test fun cancellationOnReturnDoesNotRollBackPublicationOrPostStaleToast() = runBlocking {
        var committed = false
        var notified = false
        var released = 0
        launch {
            val owner = coroutineContext.job
            gate.run {
                backgroundPng {
                    withOwnedImage("png", { released++ }) {
                        committed = true
                        owner.cancel()
                        saved
                    }
                }
            }
            notified = true
        }.join()
        assertTrue(committed)
        assertEquals(1, released)
        assertFalse(notified)
        assertEquals(saved, gate.run { saved })
    }

    @Test fun coroutineCancellationIsNeverMappedToStorageFailure() = runBlocking {
        var completed = false
        val child = launch {
            gate.run { throw CancellationException("disposed") }
            completed = true
        }
        child.join()
        assertTrue(child.isCancelled)
        assertFalse(completed)
        assertEquals(saved, gate.run { saved })
    }

    private class Page : LifecycleOwner {
        override val lifecycle: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    }

    @Test fun outgoingPageCannotStartEvenIfCompositionIsStillPresent() = runBlocking {
        val page = Page()
        page.lifecycle.currentState = Lifecycle.State.STARTED
        var entered = false
        val child = launch { page.lifecycle.foregroundExport { entered = true } }
        child.join()
        assertTrue(child.isCancelled)
        assertFalse(entered)
        assertEquals(0, page.lifecycle.observerCount)
    }

    @Test fun pausingCancelsOnceWithoutReplayingOnResume() = runBlocking {
        val page = Page()
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        var attempts = 0
        var notified = false
        val child = launch(start = CoroutineStart.UNDISPATCHED) {
            page.lifecycle.foregroundExport {
                gate.run { attempts++; awaitCancellation() }
            }
            notified = true
        }
        assertEquals(1, page.lifecycle.observerCount)
        page.lifecycle.currentState = Lifecycle.State.STARTED
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        child.join()
        assertTrue(child.isCancelled)
        assertEquals(1, attempts)
        assertFalse(notified)
        assertEquals(0, page.lifecycle.observerCount)
        assertEquals(saved, page.lifecycle.foregroundExport { gate.run { saved } })
        assertEquals(0, page.lifecycle.observerCount)
    }
}
