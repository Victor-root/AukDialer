package auk.dialer.vroot.controller.util

import auk.dialer.vroot.modal.db.AukDatabase
import auk.dialer.vroot.modal.db.NumberTagDao
import auk.dialer.vroot.modal.db.NumberTagEntity
import auk.dialer.vroot.testing.AppRule
import auk.dialer.vroot.testing.SlowReading
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.get
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NumberTagsTest {
    @get:Rule
    val auk = AppRule()

    private val dao get() = auk.get<AukDatabase>().numberTagDao()
    private val store get() = auk.get<NumberTagStore>()
    private val day = 24 * 3_600_000L

    @Test
    fun aTagIsFoundUnderAnyFormOfItsNumber() {
        store.set("0612345678", " Livreur ", NumberTagDuration.Forever, 0xFF4CAF50.toInt())
        assertEquals(NumberTagEntity("0612345678", "Livreur", null, 0xFF4CAF50.toInt()), store.find("+33612345678"))
        assertNull(store.find("0712345678"))
        assertNull(store.find(null))
        assertNull(store.find(""))
    }

    @Test
    fun aTagSurvivesTheAppsRestart() {
        store.set("0612345678", "Livreur", NumberTagDuration.Forever, null)
        assertEquals("Livreur", NumberTagStore(dao).find("0612345678")?.label)
        store.remove("+33612345678")
        assertNull(NumberTagStore(dao).find("0612345678"))
        assertTrue(store.tags.value!!.isEmpty())
    }

    @Test
    fun aTagSetDuringTheFirstReadingIsKept() {
        val slow = SlowReading()
        val store = NumberTagStore(object : NumberTagDao by dao { override fun getAll() = slow.of { dao.getAll() } })
        val reading = thread { store.load() }
        slow.waitUntilRead()
        val change = thread { store.set("0612345678", "Livreur", null, null) }
        // Long enough for it to be done, were it not to wait for the reading.
        change.join(500)
        slow.release()
        reading.join()
        change.join()
        assertEquals("Livreur", store.find("0612345678")?.label)
    }

    @Test
    fun aTagEndsWhenItsTimeIsUp() {
        val before = System.currentTimeMillis()
        for ((duration, days) in listOf(NumberTagDuration.Day to 1, NumberTagDuration.Week to 7, NumberTagDuration.Month to 30)) {
            store.set("0612345678", "Livreur", duration, null)
            val end = store.find("0612345678")!!.expiresAt!!
            assertTrue("$duration", end - before in days * day..days * day + 60_000)
            assertNotNull(store.find("0612345678", now = end - 1))
            assertNull(store.find("0612345678", now = end))
        }
    }

    @Test
    fun aChangedTagKeepsItsEndUnlessANewOneIsChosen() {
        store.set("0612345678", "Livreur", NumberTagDuration.Week, null)
        val end = store.find("0612345678")!!.expiresAt
        store.set("+33612345678", "Colis", duration = null, color = 1)
        assertEquals(NumberTagEntity("+33612345678", "Colis", end, 1), store.find("0612345678"))
        assertEquals("one tag per number", 1, dao.getAll().size)
        assertEquals(1, store.tags.value!!.size)
        store.set("0612345678", "Colis", NumberTagDuration.Forever, null)
        assertNull(store.find("0612345678")!!.expiresAt)
    }

    @Test
    fun aNewTagWithoutADurationLasts() {
        store.set("0612345678", "Livreur", null, null)
        assertNull(store.find("0612345678")!!.expiresAt)
    }

    @Test
    fun anExpiredTagIsErasedOnTheNextRead() {
        dao.upsert(NumberTagEntity("1000", "vieux", System.currentTimeMillis() - 1))
        dao.upsert(NumberTagEntity("2000", "en cours", System.currentTimeMillis() + day))
        assertEquals(listOf("en cours"), store.load().map { it.label })
        assertEquals(listOf("2000"), dao.getAll().map { it.number })
    }

    @Test
    fun theTagsAreReadFromTheDatabaseOnce() {
        assertTrue(store.load().isEmpty())
        dao.upsert(NumberTagEntity("1000", "written behind its back"))
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun oneTagChangedLeavesTheOthers() {
        store.set("0611111111", "un", NumberTagDuration.Forever, null)
        store.set("0622222222", "deux", NumberTagDuration.Forever, null)
        store.set("0611111111", "UN", NumberTagDuration.Forever, null)
        assertEquals(setOf("UN", "deux"), store.tags.value!!.map { it.label }.toSet())
        store.remove("0611111111")
        assertEquals(listOf("deux"), store.tags.value!!.map { it.label })
        store.remove("0633333333")
        assertEquals(1, store.tags.value!!.size)
    }

    @Test
    fun aTagIsActiveUntilItsEnd() {
        assertTrue(NumberTagEntity("1", "a").isActive(now = Long.MAX_VALUE))
        assertTrue(NumberTagEntity("1", "a", expiresAt = 10).isActive(now = 9))
        assertFalse(NumberTagEntity("1", "a", expiresAt = 10).isActive(now = 10))
    }

    @Test
    fun theColoursOfferedAreAllDifferentAndOpaque() {
        assertEquals(9, NumberTagColors.distinct().size)
        assertTrue(NumberTagColors.all { it ushr 24 == 0xFF })
    }
}
