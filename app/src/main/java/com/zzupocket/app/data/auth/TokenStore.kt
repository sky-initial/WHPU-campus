package com.zzupocket.app.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.zzupocket.app.data.whpu.WhpuCardSessionStore
import com.zzupocket.app.data.whpu.WhpuTuitionSessionStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 令牌存储。
 *
 * ⚠️ **只存令牌，不存密码。** 代价是 userToken（约 1 个月）过期后需要重新登录一次；
 * 收益是设备上不存在可直接复用的账号密码。
 *
 * 文件名 `secure_prefs` 与 `res/xml/backup_rules.xml` / `data_extraction_rules.xml`
 * 里的排除项必须一致 —— 令牌不进任何备份。
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var casUserToken: String?
        get() = prefs.getString(KEY_CAS_USER, null)
        set(value) = prefs.edit().putString(KEY_CAS_USER, value).apply()

    var casRefreshToken: String?
        get() = prefs.getString(KEY_CAS_REFRESH, null)
        set(value) = prefs.edit().putString(KEY_CAS_REFRESH, value).apply()

    var ecardAccessToken: String?
        get() = prefs.getString(KEY_ECARD_ACCESS, null)
        set(value) = prefs.edit().putString(KEY_ECARD_ACCESS, value).apply()

    var ecardRefreshToken: String?
        get() = prefs.getString(KEY_ECARD_REFRESH, null)
        set(value) = prefs.edit().putString(KEY_ECARD_REFRESH, value).apply()

    var ecardTokenAt: Long
        get() = prefs.getLong(KEY_ECARD_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_ECARD_AT, value).apply()

    /**
     * 研究生教务（gmsstu）的**会话 Cookie**（`k=v; k2=v2` 原样字符串）。
     *
     * 那个系统只认网页 CAS 会话 Cookie、没有 JWT 可用；登录在 App 内置 WebView 里完成
     * （用户在学校自己的页面上输密码），我们只保存它落下的会话 Cookie —— 与
     * 「只存令牌、不存密码」的底线一致。
     */
    var gmsCookie: String?
        get() = prefs.getString(KEY_GMS_COOKIE, null)
        set(value) = prefs.edit().putString(KEY_GMS_COOKIE, value).apply()

    /** 上次登录研究生系统的时间（毫秒；0 = 从没登录过）。登录状态卡片展示用 */
    var gmsCookieAt: Long
        get() = prefs.getLong(KEY_GMS_COOKIE_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_GMS_COOKIE_AT, value).apply()

    /** 上次登录成功的时间，用于诊断页展示 */
    var lastLoginAt: Long
        get() = prefs.getLong(KEY_LAST_LOGIN, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_LOGIN, value).apply()

    fun whpuCardSessionStore(): WhpuCardSessionStore = object : WhpuCardSessionStore {
        override fun load(): WhpuCardSessionStore.StoredSession? {
            val token = prefs.getString(KEY_WHPU_CARD_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
            val ua = prefs.getString(KEY_WHPU_CARD_UA, null)?.takeIf { it.isNotBlank() } ?: return null
            val origin = prefs.getString(KEY_WHPU_CARD_ORIGIN, null)?.takeIf { it.isNotBlank() } ?: return null
            val feeItems = prefs.getString(KEY_WHPU_CARD_FEE_ITEMS, null)?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
            }.orEmpty()
            return WhpuCardSessionStore.StoredSession(
                token = token,
                userAgent = ua,
                origin = origin,
                observedFeeItems = feeItems,
            )
        }

        override fun save(session: WhpuCardSessionStore.StoredSession) {
            prefs.edit()
                .putString(KEY_WHPU_CARD_TOKEN, session.token)
                .putString(KEY_WHPU_CARD_UA, session.userAgent)
                .putString(KEY_WHPU_CARD_ORIGIN, session.origin)
                .putString(KEY_WHPU_CARD_FEE_ITEMS, Json.encodeToString(session.observedFeeItems))
                .apply()
        }

        override fun saveObservedFeeItems(items: Map<String, String>) {
            prefs.edit()
                .putString(KEY_WHPU_CARD_FEE_ITEMS, Json.encodeToString(items))
                .apply()
        }

        override fun clear() {
            prefs.edit()
                .remove(KEY_WHPU_CARD_TOKEN)
                .remove(KEY_WHPU_CARD_UA)
                .remove(KEY_WHPU_CARD_ORIGIN)
                .remove(KEY_WHPU_CARD_FEE_ITEMS)
                .apply()
        }
    }

    fun whpuTuitionSessionStore(): WhpuTuitionSessionStore = object : WhpuTuitionSessionStore {
        override fun load(): WhpuTuitionSessionStore.StoredSession? {
            val cookie = prefs.getString(KEY_WHPU_TUITION_COOKIE, null)?.takeIf { it.isNotBlank() } ?: return null
            val ua = prefs.getString(KEY_WHPU_TUITION_UA, null)?.takeIf { it.isNotBlank() } ?: return null
            val origin = prefs.getString(KEY_WHPU_TUITION_ORIGIN, null)?.takeIf { it.isNotBlank() } ?: return null
            return WhpuTuitionSessionStore.StoredSession(cookie = cookie, userAgent = ua, origin = origin)
        }

        override fun save(session: WhpuTuitionSessionStore.StoredSession) {
            prefs.edit()
                .putString(KEY_WHPU_TUITION_COOKIE, session.cookie)
                .putString(KEY_WHPU_TUITION_UA, session.userAgent)
                .putString(KEY_WHPU_TUITION_ORIGIN, session.origin)
                .apply()
        }

        override fun clear() {
            prefs.edit()
                .remove(KEY_WHPU_TUITION_COOKIE)
                .remove(KEY_WHPU_TUITION_UA)
                .remove(KEY_WHPU_TUITION_ORIGIN)
                .apply()
        }
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val FILE_NAME = "secure_prefs"
        private const val KEY_CAS_USER = "cas_user_token"
        private const val KEY_CAS_REFRESH = "cas_refresh_token"
        private const val KEY_ECARD_ACCESS = "ecard_access_token"
        private const val KEY_ECARD_REFRESH = "ecard_refresh_token"
        private const val KEY_ECARD_AT = "ecard_token_at"
        private const val KEY_GMS_COOKIE = "gms_cookie"
        private const val KEY_GMS_COOKIE_AT = "gms_cookie_at"
        private const val KEY_LAST_LOGIN = "last_login_at"
        private const val KEY_WHPU_CARD_TOKEN = "whpu_card_token"
        private const val KEY_WHPU_CARD_UA = "whpu_card_ua"
        private const val KEY_WHPU_CARD_ORIGIN = "whpu_card_origin"
        private const val KEY_WHPU_CARD_FEE_ITEMS = "whpu_card_fee_items"
        private const val KEY_WHPU_TUITION_COOKIE = "whpu_tuition_cookie"
        private const val KEY_WHPU_TUITION_UA = "whpu_tuition_ua"
        private const val KEY_WHPU_TUITION_ORIGIN = "whpu_tuition_origin"
    }
}
