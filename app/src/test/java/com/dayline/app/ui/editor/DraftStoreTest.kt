package com.dayline.app.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DraftStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = DraftStore(File(folder.root, "drafts"))

    @Test
    fun writesReadsAndDeletes() {
        val store = store()
        assertNull(store.read("a"))
        store.write("a", "one\ntwo ")
        assertEquals("one\ntwo ", store.read("a"))
        store.write("a", "")
        assertEquals("", store.read("a"))
        store.delete("a")
        assertNull(store.read("a"))
        store.delete("a")
    }

    @Test
    fun anIdCannotEscapeTheDirectory() {
        val store = store()
        store.write("../evil", "x")
        assertEquals("x", store.read("../evil"))
        assertEquals(1, store.count())
        assertEquals(false, File(folder.root, "evil").exists())
    }

    @Test
    fun pruneRemovesOnlyOldDrafts() {
        val store = store()
        store.write("old", "o")
        store.write("new", "n")
        store.fileFor("old").setLastModified(1_000)
        store.prune(olderThanMillis = 10_000, nowMillis = 20_000)
        assertNull(store.read("old"))
        assertEquals("n", store.read("new"))
    }

    @Test
    fun pruneNeverRemovesTheDraftInUse() {
        val store = store()
        store.write("active", "a")
        store.write("stale", "s")
        store.fileFor("active").setLastModified(1_000)
        store.fileFor("stale").setLastModified(1_000)
        store.prune(olderThanMillis = 10_000, keepIds = listOf("active"), nowMillis = 20_000)
        assertEquals("a", store.read("active"))
        assertNull(store.read("stale"))
    }
}
