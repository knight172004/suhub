package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueCodecTest {

    @Test
    fun roundTripKeepsEveryField() {
        val state = QueueState(
            paused = true,
            tasks = listOf(
                Task(
                    id = "t1",
                    url = "https://example.com/v",
                    mode = Mode.AUDIO,
                    formatId = "140",
                    title = "A song",
                    playlistIndex = 3,
                    status = TaskStatus.FAILED,
                    progress = 0.42f,
                    speed = "1.2MiB/s",
                    eta = 90,
                    error = "network",
                    fileUri = null,
                    fileName = "",
                    sizeBytes = 12345,
                    referer = "https://example.com/watch",
                    userAgent = "Agent/1",
                    cookie = "sid=1",
                    cookieHost = "example.com",
                    authHeaders = """{"host":"example.com","h":[{"n":"Authorization","v":"Bearer abc"}]}""",
                    direct = false,
                    fallbackUrl = "https://cdn.example.com/v.mp4"
                ),
                Task(
                    id = "t2",
                    url = "https://example.com/w",
                    mode = Mode.VIDEO,
                    status = TaskStatus.DONE,
                    progress = 1f,
                    fileUri = "content://media/external/video/media/1",
                    fileName = "w.mp4",
                    sizeBytes = 999
                )
            )
        )
        val restored = QueueCodec.decode(QueueCodec.encode(state))
        assertEquals(state, restored)
    }

    @Test
    fun roundTripKeepsChecksumFields() {
        val task = Task(
            id = "t3",
            url = "https://example.com/x",
            mode = Mode.VIDEO,
            sourceHash = "sha256:" + "a".repeat(64),
            checksum = Checksum.RESULT_OK
        )
        val restored = QueueCodec.decode(QueueCodec.encode(QueueState(tasks = listOf(task))))
        assertEquals(task, restored.tasks[0])
        assertEquals(Checksum.RESULT_OK, restored.tasks[0].checksum)
    }

    @Test
    fun decodeOldTaskWithoutAuthHeadersStaysEmpty() {
        val raw = """{"paused":false,"tasks":[{"id":"a","url":"https://a","mode":"VIDEO","status":"QUEUED"}]}"""
        val state = QueueCodec.decode(raw)
        assertEquals("", state.tasks[0].authHeaders)
    }

    @Test
    fun decodeGarbageReturnsEmptyState() {
        assertEquals(QueueState(), QueueCodec.decode("not json"))
        assertEquals(QueueState(), QueueCodec.decode(null))
        assertEquals(QueueState(), QueueCodec.decode(""))
    }

    @Test
    fun decodeNullAndEmptyFormatIdStayNull() {
        val raw = """{"paused":false,"tasks":[{"id":"a","url":"https://a","mode":"VIDEO","status":"QUEUED","formatId":null},{"id":"b","url":"https://b","mode":"VIDEO","status":"QUEUED","formatId":""}]}"""
        val state = QueueCodec.decode(raw)
        assertEquals(2, state.tasks.size)
        assertNull(state.tasks[0].formatId)
        assertNull(state.tasks[1].formatId)
    }

    @Test
    fun decodeSkipsEntriesWithoutIdOrUrl() {
        val raw = """{"paused":false,"tasks":[{"id":"","url":"https://a"},{"id":"b","url":""},{"id":"c","url":"https://c","mode":"VIDEO","status":"QUEUED"}]}"""
        val state = QueueCodec.decode(raw)
        assertEquals(listOf("c"), state.tasks.map { it.id })
        assertNull(state.tasks[0].formatId)
    }
}
