package com.zzupocket.app.data.whpu

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class WhpuCampusServiceTest {
    @Test fun mobilePortalKeepsAndroidAndInstalledEngineVersion() {
        val mobile = "Mozilla/5.0 (Linux; Android 16; Device Build/TEST; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/154.0.8037.106 Mobile Safari/537.36"
        val browser = campusMobileUserAgent(mobile)
        assertTrue(browser.contains("Chrome/154.0.8037.106"))
        assertTrue(browser.contains("Android 16"))
        assertTrue(browser.contains("Mobile Safari/537.36"))
        assertFalse(browser.contains("X11"))
        assertFalse(browser.contains("; wv"))
        assertFalse(browser.contains("Version/4.0"))
        assertEquals(browser, campusMobileUserAgent(browser))
    }
    @Test fun tabletUsesMobileCardRoutingWithoutChangingItsEngineVersion() {
        val tablet = "Mozilla/5.0 (Linux; Android 16; Tablet; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/154.0.8037.106 Safari/537.36"
        val browser = campusMobileUserAgent(tablet)
        assertTrue(browser.contains("Android 16; Tablet"))
        assertTrue(browser.contains("Chrome/154.0.8037.106 Mobile Safari/537.36"))
        assertEquals(browser, campusMobileUserAgent(browser))
    }
    @Test fun entriesAreAllowedAndContainNoSessionOrFixedDate() {
        WhpuCampusService.entries.forEach { service ->
            assertTrue(service.allows(service.entry))
            val keys = service.entry.toHttpUrl().queryParameterNames
            assertFalse(keys.any { it in setOf("wfw_token", "token", "ticket", "day", "synjones-auth") })
        }
    }
    @Test fun cardAndElectricityShareOnlyVerifiedPortalHandoffs() {
        listOf(WhpuCampusService.CARD, WhpuCampusService.ELECTRICITY).forEach {
            assertTrue(it.allows("https://cas.whpu.edu.cn/cas/login"))
            assertTrue(it.allows("https://sec.whpu.edu.cn/"))
            assertTrue(it.allows("https://ecardapp.whpu.edu.cn/plat/shouyeUser"))
            assertTrue(it.allows("https://ecardfwdt.whpu.edu.cn/"))
            assertTrue(it.allows("https://ecampus.xzxpay.com.cn/"))
            assertTrue(it.allows("https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb"))
            assertTrue(it.allows("https://payapp.weixin.qq.com/"))
            assertFalse(it.allows("https://ecardfwdt.whpu.edu.cn.evil.example/"))
            assertFalse(it.allows("https://jwglxt.whpu.edu.cn/"))
            assertFalse(it.allows(SEAT_ENTRY))
        }
    }

    @Test fun externalWeChatPaymentIsScopedToCardAndElectricityAndAddsReferer() {
        listOf(WhpuCampusService.CARD, WhpuCampusService.ELECTRICITY).forEach { service ->
            assertTrue(service.isExternalPaymentUri("weixin://wap/pay?prepayid=synthetic"))
            assertFalse(service.isExternalPaymentUri("weixin://"))
            assertFalse(service.isExternalPaymentUri("weixin://wap/pay?a=1 b=2"))
            assertFalse(service.isExternalPaymentUri("javascript:alert(1)"))
            assertFalse(service.isExternalPaymentUri("intent://scan/#Intent;end"))
            assertEquals(
                "https://ecampus.xzxpay.com.cn/",
                service.wechatPayReferer(
                    "https://ecampus.xzxpay.com.cn/pay/order",
                    "https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb",
                ),
            )
            assertNull(
                service.wechatPayReferer(
                    "https://evil.example/",
                    "https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb",
                ),
            )
            assertNull(
                service.wechatPayReferer(
                    "https://ecardapp.whpu.edu.cn/plat/shouyeUser",
                    "https://ecardapp.whpu.edu.cn/plat/other",
                ),
            )
        }
        assertFalse(WhpuCampusService.SEAT.isExternalPaymentUri("weixin://wap/pay?prepayid=synthetic"))
        assertNull(
            WhpuCampusService.SEAT.wechatPayReferer(
                SEAT_ENTRY,
                "https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb",
            ),
        )
    }
    @Test fun navigationDoesNotAllowLookalikeHostsCredentialsPortsOrCleartext() {
        val service = WhpuCampusService.SEAT
        assertTrue(service.allows("https://passport2.chaoxing.com/login"))
        assertFalse(service.allows("https://passport2.chaoxing.com.evil.example/login"))
        listOf("https://office.chaoxing.com.evil.example/", "https://evil.example/?next=office.chaoxing.com",
            "https://user:pass@office.chaoxing.com/", "https://office.chaoxing.com:444/",
            "http://office.chaoxing.com/", "javascript:alert(1)", "file:///data/local/tmp/test").forEach {
            assertFalse(it, service.allows(it))
        }
    }
    @Test fun libraryCleartextIsExternalOnlyAndDiagnosticsOmitQueries() {
        WhpuCampusService.entries.forEach { assertFalse(it.allows(LIBRARY_ENTRY)) }
        assertEquals("https://office.chaoxing.com:443", WhpuWebPolicy.navigationOrigin("https://office.chaoxing.com/path?token=synthetic"))
    }

    @Test fun cardWebHandoffAcceptsBothOfficialCardOriginsAndStripsBearerPrefix() {
        assertTrue(WhpuCardWebHandoff.allows("https://ecardapp.whpu.edu.cn/plat/shouyeUser"))
        assertTrue(WhpuCardWebHandoff.allows("https://ecardfwdt.whpu.edu.cn/plat/shouyeUser#/charge"))
        assertFalse(WhpuCardWebHandoff.allows("https://e.whpu.edu.cn/"))
        assertFalse(WhpuCardWebHandoff.allows("http://ecardfwdt.whpu.edu.cn/"))
        assertFalse(WhpuCardWebHandoff.allows("https://ecardfwdt.whpu.edu.cn.evil.example/"))

        val stripped = WhpuCardWebHandoff.decodeCallback("\"{\\\"token\\\":\\\"bearer synthetic-tok\\\",\\\"type\\\":\\\"bearer\\\"}\"")
        assertEquals("synthetic-tok", stripped.token)
        assertEquals("bearer", stripped.type)
    }

    @Test fun tuitionAllowsOfficialOriginsWeChatPaymentAndStrictCookieHandoff() {
        val service = WhpuCampusService.TUITION
        assertTrue(service.allows("https://e.whpu.edu.cn/"))
        assertTrue(service.allows("https://cas.whpu.edu.cn/authserver/login"))
        assertTrue(service.allows("https://sec.whpu.edu.cn/"))
        assertTrue(service.allows(WHPU_TUITION_ENTRY))
        assertTrue(service.allows("https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb"))
        assertTrue(service.allows("https://payapp.weixin.qq.com/"))
        assertFalse(service.allows("https://wssf.whpu.edu.cn.evil.example/wsyh/aAppPage/index.aspx"))
        assertFalse(service.allows("http://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx"))
        assertEquals(
            "https://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx?ticket=ST-synthetic",
            service.httpsUpgradeUrl(
                "http://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx?ticket=ST-synthetic",
                method = "GET",
                isMainFrame = true,
            ),
        )
        assertNull(
            service.httpsUpgradeUrl(
                "http://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx",
                method = "POST",
                isMainFrame = true,
            ),
        )
        assertNull(
            WhpuCampusService.CARD.httpsUpgradeUrl(
                "http://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx",
                method = "GET",
                isMainFrame = true,
            ),
        )
        assertFalse(service.allows("https://jwglxt.whpu.edu.cn/"))

        assertTrue(service.isExternalPaymentUri("weixin://wap/pay?prepayid=synthetic"))
        assertEquals(
            "https://wssf.whpu.edu.cn/",
            service.wechatPayReferer(
                "https://wssf.whpu.edu.cn/wsyh/aAppPage/BankPagePay.aspx",
                "https://wx.tenpay.com/cgi-bin/mmpayweb-bin/checkmweb",
            ),
        )

        assertTrue(WhpuTuitionWebHandoff.isAuthenticatedPage(WHPU_TUITION_ENTRY))
        assertFalse(WhpuTuitionWebHandoff.isAuthenticatedPage("https://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx#/loginTemp/loginIng"))
        assertFalse(WhpuTuitionWebHandoff.isAuthenticatedPage("https://wssf.whpu.edu.cn/wsyh/login.aspx"))
        assertEquals(
            "ASP.NET_SessionId=synthetic-val; lang=zh",
            WhpuTuitionWebHandoff.sanitizeCookie(" ASP.NET_SessionId=synthetic-val; ; lang=zh "),
        )
        assertNull(WhpuTuitionWebHandoff.sanitizeCookie("ASP.NET_SessionId=bad\r\nInject: 1"))
    }
}
