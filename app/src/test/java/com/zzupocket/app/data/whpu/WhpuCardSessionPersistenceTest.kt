package com.zzupocket.app.data.whpu

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhpuCardSessionPersistenceTest {

    private class FakeCardSessionStore : WhpuCardSessionStore {
        var stored: WhpuCardSessionStore.StoredSession? = null
        var saveCount = 0
        var clearCount = 0

        override fun load(): WhpuCardSessionStore.StoredSession? = stored

        override fun save(session: WhpuCardSessionStore.StoredSession) {
            stored = session
            saveCount += 1
        }

        override fun saveObservedFeeItems(items: Map<String, String>) {
            val current = stored ?: return
            stored = WhpuCardSessionStore.StoredSession(
                token = current.token,
                userAgent = current.userAgent,
                origin = current.origin,
                observedFeeItems = LinkedHashMap(items),
            )
        }

        override fun clear() {
            stored = null
            clearCount += 1
        }
    }

    @Test fun acceptPersistsAndNewSessionInstanceRestoresAcrossRestart() = runTest {
        val store = FakeCardSessionStore()
        val first = WhpuCardSession(store)
        first.recordObservedFeeItem("201", "示例照明电费")
        first.accept(
            token = "synthetic-persisted-token",
            userAgent = "synthetic-mobile-ua",
            origin = "https://ecardfwdt.whpu.edu.cn",
        )

        val restored = WhpuCardSession(store)
        val lease = restored.capture()
        assertEquals("bearer synthetic-persisted-token", lease.authorization)
        assertEquals("synthetic-mobile-ua", lease.userAgent)
        assertEquals("https://ecardfwdt.whpu.edu.cn", lease.origin)
        assertEquals(listOf(WhpuElectricityFeeItem("201", "示例照明电费", dynamic = true)), restored.observedFeeItems())
    }

    @Test fun acceptIfDifferentSkipsDuplicateTokenWithoutBumpingRevision() = runTest {
        val store = FakeCardSessionStore()
        val session = WhpuCardSession(store)
        assertTrue(
            session.acceptIfDifferent(
                token = "synthetic-token-1",
                userAgent = "synthetic-ua",
                origin = "https://ecardapp.whpu.edu.cn",
            ),
        )
        val revAfterFirst = session.currentRevision()
        assertEquals(1, store.saveCount)

        assertFalse(
            session.acceptIfDifferent(
                token = "synthetic-token-1",
                userAgent = "synthetic-ua",
                origin = "https://ecardapp.whpu.edu.cn",
            ),
        )
        assertEquals(revAfterFirst, session.currentRevision())
        assertEquals(1, store.saveCount)

        assertTrue(
            session.acceptIfDifferent(
                token = "synthetic-token-2",
                userAgent = "synthetic-ua",
                origin = "https://ecardapp.whpu.edu.cn",
            ),
        )
        assertEquals(revAfterFirst + 1, session.currentRevision())
        assertEquals(2, store.saveCount)
    }

    @Test fun clearAndClearIfCurrentRespectRevisionBeforeClearingStore() = runTest {
        val store = FakeCardSessionStore()
        val session = WhpuCardSession(store)
        session.accept("synthetic-old", userAgent = "synthetic-ua")
        val oldRev = session.currentRevision()
        session.accept("synthetic-new", userAgent = "synthetic-ua")
        val newRev = session.currentRevision()

        // Stale 401 from oldRev must NOT wipe persisted new session.
        session.clearIfCurrent(oldRev)
        assertEquals("bearer synthetic-new", session.capture().authorization)
        assertEquals("synthetic-new", store.stored?.token)
        assertEquals(0, store.clearCount)

        // Matching revision clears both memory and store.
        session.clearIfCurrent(newRev)
        assertNull(store.stored)
        assertEquals(1, store.clearCount)
        assertTrue(runCatching { session.capture() }.exceptionOrNull() is WhpuCardException.SessionExpired)
    }

    @Test fun invalidStoredSessionIsSafelyIgnoredOnRestore() = runTest {
        val store = FakeCardSessionStore().apply {
            stored = WhpuCardSessionStore.StoredSession(
                token = "invalid token with space",
                userAgent = "synthetic-ua",
                origin = "https://untrusted.example.com",
            )
        }
        val session = WhpuCardSession(store)
        assertTrue(runCatching { session.capture() }.exceptionOrNull() is WhpuCardException.SessionExpired)
    }
}
