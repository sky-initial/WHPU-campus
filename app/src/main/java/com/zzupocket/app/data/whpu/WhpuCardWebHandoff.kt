package com.zzupocket.app.data.whpu

import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** User-triggered evaluation on the exact school origin; never expose a persistent JS bridge. */
object WhpuCardWebHandoff {
    const val DEFAULT_ORIGIN = "https://ecardapp.whpu.edu.cn"
    private val allowedHosts = setOf("ecardapp.whpu.edu.cn", "ecardfwdt.whpu.edu.cn")

    fun allows(url: String?): Boolean = url?.toHttpUrlOrNull()?.let {
        it.scheme == "https" && it.host in allowedHosts && it.port == 443 &&
            it.username.isEmpty() && it.password.isEmpty()
    } == true

    fun canonicalOrigin(url: String?): String? = url?.toHttpUrlOrNull()?.takeIf {
        it.scheme == "https" && it.host in allowedHosts && it.port == 443 &&
            it.username.isEmpty() && it.password.isEmpty()
    }?.let { "${it.scheme}://${it.host}" }

    /** Extract the public numeric feeitemid from a charge-app page URL (query or SPA hash query). */
    fun extractObservedFeeItemId(url: String?): String? {
        if (!allows(url) || url == null) return null
        val parsed = url.toHttpUrlOrNull() ?: return null
        val direct = parsed.queryParameter("feeitemid") ?: parsed.queryParameter("id")
        if (direct?.trim()?.toLongOrNull()?.let { it > 0 } == true) return direct.trim()
        val fragment = parsed.fragment.orEmpty()
        val queryStart = fragment.indexOf('?')
        if (queryStart < 0) return null
        val pairs = fragment.substring(queryStart + 1).split('&')
        for (pair in pairs) {
            val kv = pair.split('=', limit = 2)
            if (kv.size == 2 && kv[0] in setOf("id", "feeitemid")) {
                val candidate = kv[1].trim()
                if (candidate.toLongOrNull()?.let { it > 0 } == true) return candidate
            }
        }
        return null
    }

    val script = """
        (() => {
          if (location.origin !== 'https://ecardapp.whpu.edu.cn' && location.origin !== 'https://ecardfwdt.whpu.edu.cn') return null;
          const raw = sessionStorage.getItem('access_token')
            || localStorage.getItem('access_token')
            || sessionStorage.getItem('synjones-auth')
            || localStorage.getItem('synjones-auth');
          if (!raw) return null;
          const type = sessionStorage.getItem('token_type') || localStorage.getItem('token_type') || 'bearer';
          return JSON.stringify({token: raw, type: type, origin: location.origin});
        })()
    """.trimIndent()

    class Credentials internal constructor(
        val token: String,
        val type: String,
        val origin: String = DEFAULT_ORIGIN,
    )

    fun decodeCallback(value: String): Credentials = WhpuCardParser.parse {
        val outer = Json.parseToJsonElement(value)
        if (outer == JsonNull) throw WhpuCardException.SessionExpired()
        val payload = (outer as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Invalid callback")
        val data = Json.parseToJsonElement(payload).jsonObject
        val rawToken = (data["token"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Missing token")
        val token = rawToken.trim().let {
            if (it.startsWith("bearer ", ignoreCase = true)) it.substring(7).trim() else it
        }
        val type = (data["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Missing type")
        val rawOrigin = (data["origin"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val origin = if (rawOrigin == null) DEFAULT_ORIGIN else requireNotNull(canonicalOrigin(rawOrigin)) { "Unsupported origin" }
        require(token.isNotBlank() && token.none { it.isWhitespace() || it.isISOControl() })
        require(type.equals("bearer", ignoreCase = true))
        Credentials(token, type, origin)
    }
}
