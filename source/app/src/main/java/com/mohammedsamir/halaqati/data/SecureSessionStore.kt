package com.mohammedsamir.halaqati.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.mohammedsamir.halaqati.model.UserSession

class SecureSessionStore(ctx: Context, preferenceName: String = "halaqati_secure") {
    private val prefs = EncryptedSharedPreferences.create(
        ctx,
        preferenceName,
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    @Synchronized
    fun save(session: UserSession) {
        prefs.edit()
            .putString("a", session.accessToken)
            .putString("r", session.refreshToken)
            .putString("u", session.userId)
            .putString("e", session.email)
            .apply()
    }

    @Synchronized
    fun load(): UserSession? {
        val access = prefs.getString("a", null) ?: return null
        return UserSession(
            accessToken = access,
            refreshToken = prefs.getString("r", "").orEmpty(),
            userId = prefs.getString("u", "").orEmpty(),
            email = prefs.getString("e", "").orEmpty(),
        )
    }

    /** A late refresh must never restore a session replaced by logout or sign-in. */
    @Synchronized
    fun saveIfCurrent(expected: UserSession, next: UserSession): Boolean {
        if (load() != expected) return false
        save(next)
        return true
    }

    /** PKCE verifier of the Google sign-in in progress; one-shot, so a forged callback link cannot reuse it. */
    fun savePkce(verifier: String) { prefs.edit().putString("pkce", verifier).apply() }
    fun hasPkce(): Boolean = !prefs.getString("pkce", null).isNullOrBlank()
    fun takePkceFlag(): Boolean = hasPkce().also { if (it) prefs.edit().remove("pkce").apply() }
    fun takePkce(): String? = prefs.getString("pkce", null)?.takeIf { it.isNotBlank() }.also { prefs.edit().remove("pkce").apply() }

    /** Email of the recovery / confirmation link this install asked for, so a link for another account is refused. */
    fun savePendingEmailLink(email: String, nowMs: Long = System.currentTimeMillis()) {
        if (email.isBlank()) return
        prefs.edit().putString("email_link", email.trim()).putLong("email_link_at", nowMs).apply()
    }
    fun pendingEmailLink(): String? = prefs.getString("email_link", null)?.takeIf { it.isNotBlank() }
    fun pendingEmailLinkAt(): Long = prefs.getLong("email_link_at", 0L)
    fun clearPendingEmailLink() { prefs.edit().remove("email_link").remove("email_link_at").apply() }

    /** The current FCM registration belongs to the physical app install, not the auth session. */
    fun savePushToken(token: String) {
        if (token.isBlank()) return
        prefs.edit().putString("push_token", token).apply()
    }

    fun loadPushToken(): String? = prefs.getString("push_token", null)?.takeIf { it.isNotBlank() }

    fun clearPushToken() {
        prefs.edit().remove("push_token").apply()
    }

    @Synchronized
    internal fun clearIfCurrent(expected: UserSession): Boolean {
        if (load() != expected) return false
        clear()
        return true
    }

    /** Clear only auth material; device registration is cleaned up explicitly during logout. */
    @Synchronized
    fun clear() {
        prefs.edit()
            .remove("a")
            .remove("r")
            .remove("u")
            .remove("e")
            .apply()
    }
}
