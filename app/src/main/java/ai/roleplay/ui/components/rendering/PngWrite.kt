package ai.roleplay.ui.components.rendering

import java.io.File
import java.io.OutputStream

/** 只允许返回本次新建的项；提交前的任何失败都可以安全撤销。 */
internal interface PendingPng {
    fun open(): OutputStream?
    fun publish(): String?
    fun discard()
}

/** 原生编码器可能吸收流异常。即便最终返回 true，也不能将未写入或写坏的项发布。 */
private class CheckedSink(private val stream: OutputStream) : OutputStream() {
    private var wrote = false
    private var failed = false
    val ok get() = wrote && !failed

    private inline fun checked(operation: () -> Unit) {
        try {
            operation()
        } catch (error: Throwable) {
            failed = true
            throw error
        }
    }

    override fun write(b: Int) = checked { stream.write(b); wrote = true }
    override fun write(bytes: ByteArray, off: Int, len: Int) = checked {
        stream.write(bytes, off, len)
        if (len > 0) wrote = true
    }
    override fun flush() = checked { stream.flush() }
}

/** 同步事务，全程在工作线程。最后一次检查后进入发布；已发布项不因返回 UI 途中取消而删除。 */
internal fun writePng(
    checkpoint: () -> Unit,
    create: () -> PendingPng?,
    compress: (OutputStream) -> Boolean,
): String? {
    checkpoint()
    val pending = create() ?: return null
    var committed = false
    try {
        checkpoint()
        val output = pending.open() ?: return null
        output.use {
            checkpoint()
            val sink = CheckedSink(it)
            if (!compress(sink) || !sink.ok) return null
            sink.flush()
        }
        checkpoint()
        val path = pending.publish() ?: return null
        committed = true
        return path
    } finally {
        if (!committed) {
            // 清理本身受文件系统/提供方限制；不能掩盖原失败或取消，也不能转删同名文件。
            try { pending.discard() } catch (_: Exception) { /* best effort */ }
        }
    }
}

/** API 26–28：目录不可用时不回退到进程相对路径。独占创建，重名时另取文件名。 */
internal fun privatePng(directory: File?, name: String): PendingPng? {
    if (directory == null || (!directory.isDirectory && !directory.mkdirs())) return null
    if (name != File(name).name || !name.endsWith(".png")) return null
    for (index in 0..99) {
        val file = File(directory, if (index == 0) name else "${name.removeSuffix(".png")} ($index).png")
        if (!file.createNewFile()) continue
        return object : PendingPng {
            override fun open() = file.outputStream()
            override fun publish() = file.absolutePath
            override fun discard() { file.delete() }
        }
    }
    return null
}
