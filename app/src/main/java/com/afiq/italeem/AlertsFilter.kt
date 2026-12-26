package com.afiq.italeem

// MARK: - Hybrid Alert Deduplication & Thread Stacking (matches iOS AlertsFilter.swift)

data class AlertGroup(
    val id: String,
    val primary: Notif,
    val extras: List<Notif>
) {
    val totalCount: Int get() = 1 + extras.size
    val allItems: List<Notif> get() = listOf(primary) + extras
}

object AlertsFilter {
    private fun norm(raw: String?): String =
        (raw ?: "").plainText.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun dedupeKey(n: Notif): String {
        val subj = norm(n.subject)
        val body = norm(n.smallmessage ?: n.text ?: n.fullmessage).take(100)
        return "dup|$subj|$body"
    }

    private fun threadKey(n: Notif): String {
        val url = (n.contexturl ?: "").trim().substringBefore("#")
        if (url.isNotEmpty() && (url.contains("d=") || url.contains("id="))) {
            return "url|$url"
        }
        val subj = norm(n.subject)
            .replace(Regex("""^(re|fwd|reminder|updated?)\s*[:\-]\s*"""), "")
            .trim()
        return "subj|$subj"
    }

    /** Groups duplicate alerts and/or same-thread alerts, keeping the newest notification on top. */
    fun group(items: List<Notif>, dedupe: Boolean, stack: Boolean): List<AlertGroup> {
        val sorted = items.sortedByDescending { it.timecreated ?: 0L }
        if (!dedupe && !stack) {
            return sorted.map { AlertGroup(it.id.toString(), it, emptyList()) }
        }
        val buckets = linkedMapOf<String, MutableList<Notif>>()
        for (n in sorted) {
            val key = when {
                stack -> threadKey(n)
                dedupe -> dedupeKey(n)
                else -> n.id.toString()
            }
            buckets.getOrPut(key) { mutableListOf() }.add(n)
        }
        return buckets.entries.map { (k, list) ->
            AlertGroup(id = "$k-${list.first().id}", primary = list.first(), extras = list.drop(1))
        }
    }
}
