package com.zzupocket.app.data.whpu

import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * 校内域名（如 jwglxt.whpu.edu.cn）同时解析出 IPv4 与 CERNET2 教育网 IPv6（AAAA）地址。
 * 在 5G 移动数据等双栈网络下，Android 默认将 IPv6 排在首位，但运营商直连教育网 IPv6 常丢包超时，
 * 导致 OkHttp 等待连接超时而不回退 IPv4。
 *
 * 将 IPv4 排在 IPv6 之前并保留 IPv6 作为纯 IPv6 环境兜底。
 */
internal object WhpuPreferIpv4Dns : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        order(Dns.SYSTEM.lookup(hostname))

    internal fun order(addresses: List<InetAddress>): List<InetAddress> {
        val (ipv4, other) = addresses.partition { it is Inet4Address }
        return ipv4 + other
    }
}

internal fun OkHttpClient.Builder.withWhpuPreferIpv4Dns(base: OkHttpClient): OkHttpClient.Builder = apply {
    if (base.dns === Dns.SYSTEM) dns(WhpuPreferIpv4Dns)
}

internal suspend fun Call.awaitAcademicBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(WhpuAcademicException.Network(e))
        }
        override fun onResponse(call: Call, response: Response) {
            try {
                val body = response.academicBody()
                if (continuation.isActive) continuation.resume(body)
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    })
}

internal fun Response.academicBody(): String = use {
    when {
        code == 401 || isRedirect -> throw WhpuAcademicException.SessionExpired()
        code == 403 -> throw WhpuAcademicException.Forbidden()
        !isSuccessful -> throw WhpuAcademicException.Http(code)
    }
    val text = try { body?.string().orEmpty() } catch (e: IOException) {
        throw WhpuAcademicException.Network(e)
    }
    if (text.trimStart().startsWith("<")) {
        if (text.contains("waf拦截", ignoreCase = true)) throw WhpuAcademicException.Forbidden()
        if (Regex("type\\s*=\\s*['\"]?password|login_slogin|cas/login", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            throw WhpuAcademicException.SessionExpired()
        }
        throw WhpuAcademicException.Parse(IllegalArgumentException("Unexpected HTML response"))
    }
    text
}

internal inline fun <T> parseAcademicData(parse: () -> T): T = try { parse() } catch (e: IllegalArgumentException) {
    throw WhpuAcademicException.Parse(e)
} catch (e: IllegalStateException) {
    throw WhpuAcademicException.Parse(e)
}
