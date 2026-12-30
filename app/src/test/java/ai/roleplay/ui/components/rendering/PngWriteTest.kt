package ai.roleplay.ui.components.rendering

import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 测同步事务、真实 JVM 文件和故障注入；不模拟 Android 内容提供方的实现。 */
class PngWriteTest {
    @get:Rule val temp = TemporaryFolder()
    private val events = mutableListOf<String>()
    private val failure = IOException("injected io failure")

    private inner class Pending(private val fault: String = "") : PendingPng {
        fun step(name: String) {
            events.add(name)
            if (fault == name) throw failure
        }

        override fun open(): OutputStream? {
            step("open")
            if (fault == "no stream") return null
            return object : OutputStream() {
                override fun write(b: Int) = step("write")
                override fun flush() = step("flush")
                override fun close() = step("close")
            }
        }

        override fun publish(): String? {
            step("publish")
            return if (fault == "not published") null else "saved"
        }

        override fun discard() = step("delete")
    }

    private fun write(fault: String = "", compress: (OutputStream) -> Boolean = { it.write(1); true }) =
        writePng({}, { Pending(fault) }, compress)

    @Test fun mustCloseOutputBeforePublishing() {
        assertEquals("saved", write())
        assertEquals(listOf("open", "write", "flush", "close", "publish"), events)
    }

    @Test fun noCreationNoCompressionNoDelete() {
        assertNull(writePng({}, { null }) { error("not created") })
        assertTrue(events.isEmpty())
    }

    @Test fun nullStreamDiscardsExactlyItsPendingEntry() {
        assertNull(write("no stream"))
        assertEquals(listOf("open", "delete"), events)
    }

    @Test fun falseAfterPartialWriteIsNotSuccess() {
        assertNull(write { it.write(byteArrayOf(1)); false })
        assertEquals(listOf("open", "write", "close", "delete"), events)
    }

    @Test fun trueButZeroOutputIsRejected() {
        assertNull(write { it.write(byteArrayOf()); true })
        assertEquals(listOf("open", "close", "delete"), events)
    }

    @Test fun encoderCannotHideAnIoFailure() {
        for (fault in listOf("write", "flush")) {
            events.clear()
            assertNull(write(fault) { stream ->
                runCatching { stream.write(42); stream.flush() }
                true
            })
            assertFalse("publish" in events)
            assertEquals(listOf("close", "delete"), events.takeLast(2))
        }
    }

    @Test fun ioExceptionsDeleteOnceEvenIfCloseFails() {
        for (fault in listOf("open", "write", "flush", "close", "publish")) {
            events.clear()
            assertSame(failure, assertThrows(IOException::class.java) { write(fault) })
            assertEquals("delete", events.last())
            assertEquals(1, events.count { it == "delete" })
            assertEquals(if (fault == "open") 0 else 1, events.count { it == "close" })
            if (fault != "publish") assertFalse("publish" in events)
        }
    }

    @Test fun swallowedPartialArrayWriteIsNotPublishableDespiteEarlierBytes() {
        val pending = object : PendingPng {
            override fun open() = object : OutputStream() {
                override fun write(b: Int) = Unit
                override fun write(b: ByteArray, off: Int, len: Int) { throw failure }
            }
            override fun publish(): String = error("stream failed")
            override fun discard() { events.add("delete") }
        }
        assertNull(writePng({}, { pending }) {
            it.write(1)
            runCatching { it.write(byteArrayOf(2, 3)) }
            true
        })
        assertEquals(listOf("delete"), events)
    }

    @Test fun noRowUpdatedMeansNotPublished() {
        assertNull(write("not published"))
        assertEquals(listOf("close", "publish", "delete"), events.takeLast(3))
    }

    @Test fun cancellationAtEveryCheckpointNeverPublishes() {
        for (at in 1..4) {
            var count = 0
            events.clear()
            assertThrows(CancellationException::class.java) {
                writePng({ if (++count == at) throw CancellationException() }, { Pending() }) { it.write(1); true }
            }
            assertFalse("publish" in events)
            assertEquals(if (at == 1) 0 else 1, events.count { it == "delete" })
            assertEquals(if (at <= 2) 0 else 1, events.count { it == "close" })
        }
    }

    @Test fun cleanupFailureCannotReplaceOriginalCancellation() {
        val cause = CancellationException("left page")
        assertSame(cause, assertThrows(CancellationException::class.java) { write("delete") { throw cause } })
        assertEquals(listOf("open", "close", "delete"), events)
    }

    @Test fun oldPrivatePathSurvivesFailedAndSuccessfulCollision() {
        val old = temp.newFile("image.png").apply { writeText("keep") }
        val create = { privatePng(temp.root, old.name) }
        assertNull(writePng({}, create) { it.write(123); false })
        assertEquals(listOf(old), temp.root.listFiles()!!.toList())
        val fresh = File(writePng({}, create) { it.write(byteArrayOf(42)); true }!!)
        assertNotEquals(old, fresh)
        assertArrayEquals(byteArrayOf(42), fresh.readBytes())
        assertEquals("keep", old.readText())
    }

    @Test fun unavailableDirectoryOrPathCannotBeRedirected() {
        assertNull(privatePng(null, "image.png"))
        assertNull(privatePng(temp.newFile("file"), "image.png"))
        assertNull(privatePng(temp.newFolder("safe"), "../image.png"))
        assertFalse(File(temp.root, "image.png").exists())
    }

    @Test fun privateRollbackAlsoRunsOnCancellationAfterClose() {
        val folder = File(temp.root, "new")
        var cancelled = false
        assertThrows(CancellationException::class.java) {
            writePng({ if (cancelled) throw CancellationException() }, { privatePng(folder, "file.png") }) {
                it.write(20)
                cancelled = true
                true
            }
        }
        assertTrue(folder.listFiles()!!.isEmpty())
    }
}
