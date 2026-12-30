package com.driveunion.application.data

import android.content.Context

/** The connected account emails, primary first. Stored only on this phone. */
class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)

    fun list(): List<String> =
        prefs.getString(KEY, "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun add(email: String) { if (email !in list()) save(list() + email) }
    fun remove(email: String) = save(list() - email)
    fun makePrimary(email: String) = save(listOf(email) + (list() - email))

    private fun save(emails: List<String>) = prefs.edit().putString(KEY, emails.joinToString("\n")).apply()

    private companion object { const val KEY = "emails" }
}
