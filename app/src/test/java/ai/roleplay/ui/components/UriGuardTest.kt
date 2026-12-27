package ai.roleplay.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** W0-13：沙箱路径包含判定（纯逻辑，JVM 可测）。 */
class UriGuardTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun privateRootContainment() {
        val root = tmp.newFolder("files")
        val sub = File(root, "images").apply { mkdirs() }
        assertTrue(UriGuard.isUnderPrivateRoots(File(sub, "a.png"), listOf(root)))
        assertTrue("根目录本身也算", UriGuard.isUnderPrivateRoots(root, listOf(root)))
    }

    @Test
    fun traversalBlocked() {
        val root = tmp.newFolder("files")
        val target = File(root, "../secret.txt") // canonical 解析后在根外
        assertFalse(UriGuard.isUnderPrivateRoots(target, listOf(root)))
        val deep = File(root, "a/b/../../..")
        assertFalse(UriGuard.isUnderPrivateRoots(deep, listOf(root)))
    }

    @Test
    fun absoluteOutsideBlocked() {
        val root = tmp.newFolder("files")
        assertFalse(UriGuard.isUnderPrivateRoots(File("/etc/passwd"), listOf(root)))
        assertFalse(UriGuard.isUnderPrivateRoots(File("/data/data/com.other.app/files/a.png"), listOf(root)))
    }

    @Test
    fun prefixSimilarNameBlocked() {
        // 防「前缀同名目录」逃逸：/data/files-evil 不算 /data/files 之内
        val root = tmp.newFolder("files")
        val evil = File(root.parentFile, "files-evil/x.png")
        assertFalse(UriGuard.isUnderPrivateRoots(evil, listOf(root)))
    }

    @Test
    fun multipleRootsAndEmpty() {
        val r1 = tmp.newFolder("a")
        val r2 = tmp.newFolder("b")
        assertTrue(UriGuard.isUnderPrivateRoots(File(r2, "x.png"), listOf(r1, r2)))
        assertFalse("空根列表一律拒绝", UriGuard.isUnderPrivateRoots(File(r1, "x.png"), emptyList()))
    }
}