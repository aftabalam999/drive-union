package com.driveunion.application.core

/** One Drive account's storage. [limit] is null when Google reports no limit. */
data class Quota(val email: String, val limit: Long?, val usage: Long) {
    val free: Long get() = if (limit == null) Long.MAX_VALUE else (limit - usage).coerceAtLeast(0)
}

object Placement {
    /** Space kept free in every account so Gmail keeps receiving mail. */
    const val RESERVE: Long = 20L * 1024 * 1024

    /**
     * The account an upload of [size] bytes goes to: the first one, in the user's order
     * (primary first), that has room. Null when no single account can hold the file.
     */
    fun pick(accounts: List<Quota>, size: Long): Quota? = accounts.firstOrNull { fits(it, size) }

    fun fits(q: Quota, size: Long): Boolean =
        q.limit == null || q.free - RESERVE >= size.coerceAtLeast(0)

    /** Combined limit and usage of the accounts that have a limit. */
    fun total(accounts: List<Quota>): Pair<Long, Long> {
        val limited = accounts.filter { it.limit != null }
        return limited.sumOf { it.limit!! } to limited.sumOf { it.usage }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var i = -1
    while (value >= 1024 && i < units.lastIndex) { value /= 1024; i++ }
    val text = if (value >= 100) "%.0f".format(value) else "%.1f".format(value)
    return "$text ${units[i]}"
}
