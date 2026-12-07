package dev.andikune.iocams

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogStoreTest {
    @Test fun savesAndReadsCrashStackTrace() {
        val directory = createTempDir(prefix = "iocam-crash-test")
        try {
            val store = CrashLogStore(File(directory, "crash/last-crash.txt"))
            store.save(IllegalStateException("test crash"), 0L)
            val log = store.read()
            assertNotNull(log)
            assertTrue(log!!.contains("IllegalStateException"))
            assertTrue(log.contains("test crash"))
            assertTrue(store.hasLog())
        } finally { directory.deleteRecursively() }
    }

    @Test fun deletesCrashLog() {
        val directory = createTempDir(prefix = "iocam-crash-test")
        try {
            val store = CrashLogStore(File(directory, "crash/last-crash.txt"))
            store.save(RuntimeException("remove me"))
            assertTrue(store.delete())
            assertFalse(store.hasLog())
            assertTrue(store.read() == null)
        } finally { directory.deleteRecursively() }
    }
}
