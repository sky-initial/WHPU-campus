package com.zzupocket.app.data.whpu

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhpuElectricityBatchRefreshTest {
    private val owner = WhpuCardOwner("101")
    private val acRoom = ElectricityFixture.room
    private val lightingRoom = ElectricityFixture.lightingRoom

    @Test fun batchRefreshUpdatesAllRoomsAndPreservesOrderAndSelection() = runTest {
        val previous = WhpuElectricityCache(
            owner = owner,
            readings = listOf(
                WhpuElectricityReading(acRoom, WhpuElectricityValue("10.00", WhpuElectricityReadingKind.YUAN), 100L),
                WhpuElectricityReading(lightingRoom, WhpuElectricityValue("20.00", WhpuElectricityReadingKind.YUAN), 100L),
            ),
            selectedRoom = lightingRoom,
        )
        val source = WhpuElectricitySource { room ->
            when (room) {
                acRoom -> WhpuElectricitySnapshot(1L, room, WhpuElectricityValue("35.50", WhpuElectricityReadingKind.YUAN))
                lightingRoom -> WhpuElectricitySnapshot(1L, room, WhpuElectricityValue("48.20", WhpuElectricityReadingKind.YUAN))
                else -> error("unexpected room")
            }
        }

        val collected = collectElectricityBatch(listOf(acRoom, lightingRoom), revision = 1L, source = source)
        assertTrue(collected.failedRooms.isEmpty())
        assertEquals(2, collected.succeeded.size)

        val merged = mergeElectricityBatchCache(owner, previous, collected.succeeded, fetchedAt = 999L)
        assertEquals(listOf(acRoom, lightingRoom), merged.readings.map { it.room })
        assertEquals(lightingRoom, merged.selectedRoom)
        assertEquals("35.50", merged.readings[0].value.number)
        assertEquals(999L, merged.readings[0].fetchedAt)
        assertEquals("48.20", merged.readings[1].value.number)
        assertEquals(999L, merged.readings[1].fetchedAt)
    }

    @Test fun partialFailureUpdatesSucceededRoomAndKeepsOldCacheForFailedRoom() = runTest {
        val previous = WhpuElectricityCache(
            owner = owner,
            readings = listOf(
                WhpuElectricityReading(acRoom, WhpuElectricityValue("10.00", WhpuElectricityReadingKind.YUAN), 100L),
                WhpuElectricityReading(lightingRoom, WhpuElectricityValue("20.00", WhpuElectricityReadingKind.YUAN), 100L),
            ),
            selectedRoom = acRoom,
        )
        val source = WhpuElectricitySource { room ->
            if (room == acRoom) {
                WhpuElectricitySnapshot(1L, room, WhpuElectricityValue("35.50", WhpuElectricityReadingKind.YUAN))
            } else {
                throw WhpuElectricityException.Http(503)
            }
        }

        val collected = collectElectricityBatch(listOf(acRoom, lightingRoom), revision = 1L, source = source)
        assertEquals(listOf(lightingRoom), collected.failedRooms)
        assertEquals(1, collected.succeeded.size)

        val merged = mergeElectricityBatchCache(owner, previous, collected.succeeded, fetchedAt = 500L)
        assertEquals("35.50", merged.readings[0].value.number)
        assertEquals(500L, merged.readings[0].fetchedAt)
        assertEquals("20.00", merged.readings[1].value.number)
        assertEquals(100L, merged.readings[1].fetchedAt)
        assertEquals(acRoom, merged.selectedRoom)
    }

    @Test fun sessionExpiredAbortsBatchImmediatelyWithoutQueryingRemainingRooms() = runTest {
        var queries = 0
        val source = WhpuElectricitySource {
            queries += 1
            throw WhpuElectricityException.SessionExpired()
        }

        val err = runCatching {
            collectElectricityBatch(listOf(acRoom, lightingRoom), revision = 1L, source = source)
        }.exceptionOrNull()
        assertTrue(err is WhpuElectricityException.SessionExpired)
        assertEquals(1, queries)
    }

    @Test fun allRoomsFailingRethrowsFirstError() = runTest {
        val source = WhpuElectricitySource {
            throw WhpuElectricityException.Http(503)
        }
        val err = runCatching {
            collectElectricityBatch(listOf(acRoom, lightingRoom), revision = 1L, source = source)
        }.exceptionOrNull()
        assertTrue(err is WhpuElectricityException.Http)
        assertEquals(503, (err as WhpuElectricityException.Http).code)
    }
}
