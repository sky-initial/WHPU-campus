package com.zzupocket.app.data.whpu

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class WhpuTuitionParserTest {

    private fun wrapBaseInfo(innerJson: String): String =
        buildJsonObject { put("d", innerJson) }.toString()

    @Test fun parsesOverviewHashesStudentIdAndBuildsUnpaidFingerprint() {
        val body = wrapBaseInfo(
            """
            {
              "code": "0000",
              "ExData": {"xh": "synthetic-20260001", "xm": "测试同学"},
              "context": [{
                "qfzje": "5200",
                "SqlQfZje": "4800.00",
                "SqlQfNums": "2",
                "OracleQfZje": "400",
                "OracelQfNums": "1"
              }]
            }
            """.trimIndent(),
        )
        val (owner, summary) = WhpuTuitionParser.parseOverview(body)
        assertEquals(24, owner.id.length)
        assertFalse(owner.id.contains("20260001"))
        assertEquals("5200.00", summary.totalUnpaid)
        assertEquals("4800.00", summary.tuitionUnpaid)
        assertEquals(2, summary.tuitionUnpaidCount)
        assertEquals("400.00", summary.otherUnpaid)
        assertEquals(1, summary.otherUnpaidCount)
        assertTrue(summary.hasUnpaid)
        assertEquals("${owner.id}|5200.00|2|1", summary.unpaidFingerprint(owner.id))
    }

    @Test fun clearedOverviewHasNullUnpaidFingerprint() {
        val body = wrapBaseInfo(
            """
            {
              "code": "0000",
              "ExData": {"xh": "synthetic-cleared", "xm": "测试同学"},
              "context": [{"qfzje": "0.00", "SqlQfZje": "0.00", "SqlQfNums": "0", "OracleQfZje": "0.00", "OracelQfNums": "0"}]
            }
            """.trimIndent(),
        )
        val (owner, summary) = WhpuTuitionParser.parseOverview(body)
        assertFalse(summary.hasUnpaid)
        assertNull(summary.unpaidFingerprint(owner.id))
    }

    @Test fun parsesUnpaidTuitionDetailsAndPauseFlag() {
        val body = wrapBaseInfo(
            """
            {
              "code": "0000",
              "zje": "5200.00",
              "znums": "2",
              "sjzje": "1000.00",
              "istzjf": "0",
              "tzjfts": "系统维护暂停缴费",
              "context": [{
                "sfqjdm": "2026",
                "detil": [
                  {
                    "sfxmdm": "01",
                    "sfxmmc": "学费",
                    "ysje": "4000",
                    "tfje": "0",
                    "jmje": "200",
                    "HjAble": true,
                    "hjje": "500",
                    "sjje": "0",
                    "qfje": "3300",
                    "yjje": "3800"
                  }
                ]
              }]
            }
            """.trimIndent(),
        )
        val result = WhpuTuitionParser.parseTuitionUnpaid(body)
        assertTrue(result.paymentPaused)
        assertEquals("系统维护暂停缴费", result.pauseNotice)
        assertEquals("1000.00", result.paidTotal)
        assertEquals(1, result.items.size)
        val item = result.items.single()
        assertEquals(WhpuTuitionCategory.TUITION, item.category)
        assertEquals("2026", item.periodCode)
        assertEquals("学费", item.itemName)
        assertEquals("4000.00", item.receivableAmount)
        assertEquals("200.00", item.reductionAmount)
        assertEquals("500.00", item.deferredAmount)
        assertEquals("3300.00", item.unpaidAmount)
    }

    @Test fun parsesOrdersAndOrderDetailWithBillApplyUrl() {
        val ordersBody = wrapBaseInfo(
            """
            {
              "code": "0000",
              "context": [{
                "CxId": "cx-1001",
                "ddh": "ORD-2026-001",
                "ddrq": "2026-09-01",
                "ddsj": "10:15:00",
                "ddje": "5200",
                "jyyh": "微信支付",
                "sflx": "学费缴费",
                "jfqd": "手机端",
                "jyzt": "支付成功"
              }]
            }
            """.trimIndent(),
        )
        val orders = WhpuTuitionParser.parseOrdersPage(ordersBody)
        assertEquals(1, orders.size)
        assertTrue(orders.single().isSuccess)
        assertEquals("5200.00", orders.single().amount)

        val detailBody = wrapBaseInfo(
            """
            {
              "code": "0000",
              "scontext": {
                "Dwmc": "武汉轻工大学",
                "BillAble": true,
                "BillCreated": false,
                "IsSq": true,
                "Pid": "9988",
                "Order": {
                  "ddh": "ORD-2026-001",
                  "ddje": "5200.00",
                  "jyzt": "支付成功",
                  "jyyh": "微信支付",
                  "ddsj": "2026-09-01 10:15:00",
                  "sflx": "xf"
                },
                "Details": [{
                  "sfqjdm": "2026",
                  "context": [{"sfxmmc": "学费", "ddje": "4000"}, {"sfxmmc": "住宿费", "ddje": "1200"}]
                }]
              }
            }
            """.trimIndent(),
        )
        val detail = WhpuTuitionParser.parseOrderDetail(detailBody)
        assertTrue(detail.billAble)
        assertTrue(detail.needsApply)
        assertFalse(detail.canQueryBill)
        assertEquals("https://wssf.whpu.edu.cn/wsyh/aAppPage/BillApply.aspx?id=9988&type=pt&sflx=xf", detail.billApplyUrl)
        assertEquals(2, detail.groups.single().items.size)
    }

    @Test fun parsesReceiptsAndElectronicBillItems() {
        val receiptsBody = wrapBaseInfo(
            """
            {
              "code": "0000",
              "context": [{"sfdh": "SF-01", "sfrq": "2026-09-02", "week": "周三", "zje": "5200"}]
            }
            """.trimIndent(),
        )
        val receipts = WhpuTuitionParser.parseTuitionReceipts(receiptsBody)
        assertEquals(1, receipts.size)
        assertEquals("SF-01", receipts.single().receiptNo)

        val receiptDetailBody = wrapBaseInfo(
            """
            {
              "code": "0000",
              "scontext": {
                "Sfdh": "SF-01",
                "Sfrq": "2026-09-02",
                "BillAble": true,
                "BillCreated": true,
                "IsSq": false,
                "Pid": "7766",
                "EbillNo": "4206012600001",
                "Content": [{"sfqjdm": "2026", "sfdList": [{"sfxmmc": "学费", "jyje": "5200"}]}]
              }
            }
            """.trimIndent(),
        )
        val detail = WhpuTuitionParser.parseTuitionReceiptDetail(receiptDetailBody, "5200")
        assertTrue(detail.canQueryBill)
        assertEquals("sf", detail.billQueryType)
        assertEquals("xf", detail.billFeeType)
        assertEquals("4206012600001", detail.billNo)

        val billBody = """
            {
              "RetCode": "T",
              "Content": [
                {
                  "Name": "湖北财政电子票据",
                  "BillType": "HBDZP",
                  "ImgUrl": "https://wssf.whpu.edu.cn/wsyh/ebill/sample.png",
                  "ImgData": "",
                  "DownUrl": ""
                },
                {
                  "Name": "PDF票据",
                  "BillType": "HX",
                  "ImgUrl": "",
                  "ImgData": "pdf-token-1",
                  "DownUrl": "ebill/sample.pdf"
                }
              ]
            }
        """.trimIndent()
        val bills = WhpuTuitionParser.parseBillItems(billBody)
        assertEquals(2, bills.size)
        assertTrue(bills[0].isImageHint)
        assertEquals(listOf("https://wssf.whpu.edu.cn/wsyh/ebill/sample.png"), bills[0].candidateUrls())
        assertFalse(bills[1].isImageHint)
        assertEquals(
            listOf(
                "https://wssf.whpu.edu.cn/wsyh/ebill/sample.pdf",
                "https://wssf.whpu.edu.cn/wsyh/PdfViewer.aspx?pdfid=pdf-token-1",
            ),
            bills[1].candidateUrls(),
        )
    }

    @Test fun throwsSessionExpiredOnCode2000AndRetCodeN() {
        assertThrows(WhpuTuitionException.SessionExpired::class.java) {
            WhpuTuitionParser.parseOverview(wrapBaseInfo("""{"code":"2000","msg":"timeout"}"""))
        }
        assertThrows(WhpuTuitionException.SessionExpired::class.java) {
            WhpuTuitionParser.parseBillItems("""{"RetCode":"N","RetMsg":"expired"}""")
        }
    }

    @Test fun extractsPdfFromPdfViewerHtmlAndDecodesInlineAssets() {
        val samplePdf = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n".toByteArray()
        val b64Pdf = java.util.Base64.getEncoder().encodeToString(samplePdf)
        val html = """<html><script>setData('$b64Pdf');</script><body></body></html>"""
        val extracted = WhpuTuitionParser.extractAssetFromHtml(html, "电子票据", "https://wssf.whpu.edu.cn/wsyh/PdfViewer.aspx?pdfid=1")
        assertNotNull(extracted)
        assertTrue(extracted!!.isPdf)
        assertEquals("application/pdf", extracted.mimeType)
        assertArrayEquals(samplePdf, extracted.bytes)

        val inlinePngBill = WhpuTuitionBillItem(
            name = "内联票据",
            billType = "HBDZP",
            imgUrl = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUg==",
        )
        val inlineDecoded = inlinePngBill.decodeInlineAsset()
        assertNotNull(inlineDecoded)
        assertEquals("image/png", inlineDecoded!!.mimeType)
        assertFalse(inlineDecoded.isPdf)

        val httpAndPrefixedBill = WhpuTuitionBillItem(
            name = "HTTP票据",
            billType = "HBDZP",
            imgUrl = "http://wssf.whpu.edu.cn/wsyh/ebill/a.png",
            imgData = "../PdfViewer.aspx?pdfid=xyz123",
        )
        assertEquals(
            listOf(
                "https://wssf.whpu.edu.cn/wsyh/ebill/a.png",
                "https://wssf.whpu.edu.cn/wsyh/PdfViewer.aspx?pdfid=xyz123",
            ),
            httpAndPrefixedBill.candidateUrls(),
        )
    }
}
