package com.zzupocket.app.data.whpu

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class WhpuTuitionProviderTest {

    private class MemoryStore : WhpuTuitionSessionStore {
        var saved: WhpuTuitionSessionStore.StoredSession? = null
        override fun load() = saved
        override fun save(session: WhpuTuitionSessionStore.StoredSession) { saved = session }
        override fun clear() { saved = null }
    }

    @Test fun sessionPersistsRestoresAndAvoidsRedundantRevisions() = runTest {
        val store = MemoryStore()
        val session = WhpuTuitionSession(store)
        assertTrue(session.acceptIfDifferent("ASP.NET_SessionId=abc", "MobileUA"))
        val rev1 = session.currentRevision()
        assertFalse(session.acceptIfDifferent("ASP.NET_SessionId=abc", "MobileUA"))
        assertEquals(rev1, session.currentRevision())

        val restored = WhpuTuitionSession(store)
        val lease = restored.capture()
        assertEquals("ASP.NET_SessionId=abc", lease.cookie)
        assertEquals("MobileUA", lease.userAgent)

        restored.clear()
        assertNull(store.saved)
    }

    @Test fun providerFetchesSnapshotDetailsAndBillsFromLocalServer() = runTest {
        val server = LocalTuitionServer { path, body ->
            when (path) {
                "/wsyh/aAppPage/index.aspx/BaseInfo" -> {
                    val req = Json.parseToJsonElement(body).jsonObject
                    val method = req["methodName"]?.jsonPrimitive?.content.orEmpty()
                    val inner = when (method) {
                        "ht01" -> """{"code":"0000","ExData":{"xh":"synthetic-stu","xm":"测试"},"context":[{"qfzje":"1200","SqlQfZje":"1200","SqlQfNums":"1","OracleQfZje":"0","OracelQfNums":"0"}]}"""
                        "ht02" -> """{"code":"0000","zje":"1200","znums":"1","sjzje":"4000","istzjf":"1","tzjfts":"","context":[{"sfqjdm":"2026","detil":[{"sfxmdm":"02","sfxmmc":"住宿费","ysje":"1200","sjje":"0","qfje":"1200","yjje":"1200"}]}]}"""
                        "ht05" -> """{"code":"0000","context":[{"CxId":"c1","ddh":"D1","ddrq":"2026-09-01","ddsj":"09:00","ddje":"4000","jyyh":"微信","sflx":"学费","jfqd":"手机","jyzt":"支付成功"}]}"""
                        "ht07" -> """{"code":"0000","context":[{"sfdh":"S1","sfrq":"2026-09-01","week":"周二","zje":"4000"}]}"""
                        "ht09" -> """{"code":"0001","msg":"无记录"}"""
                        "ht06" -> """{"code":"0000","scontext":{"Dwmc":"武汉轻工大学","BillAble":true,"BillCreated":true,"IsSq":false,"Pid":"p1","Order":{"ddh":"D1","ddje":"4000","jyzt":"支付成功","jyyh":"微信","ddsj":"2026-09-01 09:00","sflx":"xf"},"Details":[{"sfqjdm":"2026","context":[{"sfxmmc":"学费","ddje":"4000"}]}]}}"""
                        else -> """{"code":"0001","msg":"empty"}"""
                    }
                    "application/json" to buildJsonObject { put("d", inner) }.toString().toByteArray()
                }
                "/wsyh/api/user/EbillData/GetBusPicture" -> {
                    val json = """{"RetCode":"T","Content":[{"Name":"电子票","BillType":"HBDZP","ImgUrl":"https://wssf.whpu.edu.cn/wsyh/bill.pdf","ImgData":"","DownUrl":""}]}"""
                    "application/json" to json.toByteArray()
                }
                else -> "text/plain" to "not found".toByteArray()
            }
        }
        server.use { srv ->
            val session = WhpuTuitionSession()
            session.accept("ASP.NET_SessionId=synthetic-1", "TestUA")
            val provider = WhpuTuitionProvider(session, baseOrigin = srv.origin)

            val snap = provider.fetchSnapshot()
            assertTrue(snap.summary.hasUnpaid)
            assertEquals("1200.00", snap.summary.totalUnpaid)
            assertEquals(1, snap.unpaidItems.size)
            assertEquals(1, snap.orders.size)
            assertEquals(1, snap.receipts.size)

            val detail = provider.fetchOrderDetail("c1")
            assertTrue(detail.canQueryBill)
            val bills = provider.fetchBillItems(detail.billPid, detail.billQueryType, detail.billFeeType)
            assertEquals(1, bills.size)
            assertEquals("电子票", bills.single().name)
        }
    }

    @Test fun providerClearsSessionWhenBackendReturnsCode2000() = runTest {
        val server = LocalTuitionServer { _, _ ->
            val body = buildJsonObject { put("d", """{"code":"2000","msg":"session lost"}""") }.toString()
            "application/json" to body.toByteArray()
        }
        server.use { srv ->
            val session = WhpuTuitionSession()
            session.accept("ASP.NET_SessionId=expired-1", "TestUA")
            val provider = WhpuTuitionProvider(session, baseOrigin = srv.origin)

            assertThrows(WhpuTuitionException.SessionExpired::class.java) {
                kotlinx.coroutines.runBlocking { provider.fetchSnapshot() }
            }
            assertThrows(WhpuTuitionException.SessionExpired::class.java) {
                kotlinx.coroutines.runBlocking { session.capture() }
            }
        }
    }

    private class LocalTuitionServer(
        private val handler: (path: String, body: String) -> Pair<String, ByteArray>,
    ) : AutoCloseable {
        private val socket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newSingleThreadExecutor()
        val origin: String = "http://127.0.0.1:${socket.localPort}"

        init {
            executor.submit {
                while (!socket.isClosed) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    client.use { conn ->
                        val input = conn.getInputStream()
                        val headerBuf = StringBuilder()
                        var prev = 0
                        while (true) {
                            val b = input.read()
                            if (b < 0) break
                            headerBuf.append(b.toChar())
                            val len = headerBuf.length
                            if (len >= 4 && headerBuf[len - 4] == '\r' && headerBuf[len - 3] == '\n' &&
                                headerBuf[len - 2] == '\r' && headerBuf[len - 1] == '\n'
                            ) break
                            prev = b
                        }
                        val lines = headerBuf.toString().split("\r\n")
                        val requestLine = lines.firstOrNull().orEmpty()
                        val path = requestLine.split(' ').getOrNull(1).orEmpty()
                        val contentLength = lines.firstOrNull { it.startsWith("Content-Length:", true) }
                            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = input.read(bodyBytes, read, contentLength - read)
                            if (n <= 0) break
                            read += n
                        }
                        val (mime, respBytes) = handler(path, String(bodyBytes, Charsets.UTF_8))
                        val out = conn.getOutputStream()
                        val headers = "HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                        out.write(headers.toByteArray(Charsets.UTF_8))
                        out.write(respBytes)
                        out.flush()
                    }
                }
            }
        }

        override fun close() {
            runCatching { socket.close() }
            executor.shutdownNow()
        }
    }
}
