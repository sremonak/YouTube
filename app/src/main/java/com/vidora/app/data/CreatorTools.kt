@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.vidora.app.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

@Serializable
data class CreatorToolsData(
    val scripts: List<PrompterScript> = emptyList(),
    val journal: List<VideoJournalEntry> = emptyList(),
    val licences: List<MediaLicence> = emptyList(),
    val budgets: List<ProductionBudget> = emptyList(),
) {
    fun checked(): CreatorToolsData {
        require(scripts.size <= 50 && journal.size <= 500 && licences.size <= 500 && budgets.size <= 100) { "Too many tool entries" }
        require(scripts.map { it.id }.distinct().size == scripts.size && journal.map { it.id }.distinct().size == journal.size &&
            licences.map { it.id }.distinct().size == licences.size && budgets.map { it.id }.distinct().size == budgets.size) { "Duplicate tool IDs" }
        scripts.forEach { it.checked() }; journal.forEach { it.checked() }; licences.forEach { it.checked() }; budgets.forEach { it.checked() }
        return this
    }
}
private fun validId(id: String) { require(id.isNotBlank() && id.length <= 100) { "Invalid entry ID" } }
private fun validTitle(title: String) { require(title.isNotBlank() && title.length <= 120) { "Use a title of 1–120 characters" } }

@Serializable
data class PrompterScript(val id: String = UUID.randomUUID().toString(), val title: String, val text: String,
    @EncodeDefault val updatedAt: Long = System.currentTimeMillis()) {
    fun checked(): PrompterScript {
        validId(id); validTitle(title)
        require(text.isNotBlank() && text.length <= 50000) { "Script must contain 1–50,000 characters" }
        return copy(title = title.trim())
    }
}
@Serializable
data class VideoJournalEntry(val id: String = UUID.randomUUID().toString(), val title: String, val date: String,
    val note: String = "", val mediaUri: String = "", val audio: Boolean = false) {
    fun checked(): VideoJournalEntry {
        validId(id); validTitle(title); LocalDate.parse(date)
        require(note.length <= 12000) { "Journal note is too long" }
        require(mediaUri.isEmpty() || (mediaUri.startsWith("content://") && mediaUri.length <= 8000)) { "Choose a local document" }
        return copy(title = title.trim())
    }
}
@Serializable
data class MediaLicence(val id: String = UUID.randomUUID().toString(), val title: String, val creator: String = "",
    val source: String = "", val terms: String, val expires: String = "", val evidence: String = "") {
    fun checked(): MediaLicence {
        validId(id); validTitle(title)
        require(creator.length <= 300 && source.length <= 2000 && terms.isNotBlank() && terms.length <= 4000 && evidence.length <= 8000) { "Check licence fields and their lengths" }
        if (expires.isNotBlank()) LocalDate.parse(expires)
        return copy(title = title.trim())
    }
    fun status(today: LocalDate = LocalDate.now()): String {
        if (expires.isBlank()) return "No expiry recorded"
        val date = runCatching { LocalDate.parse(expires) }.getOrNull() ?: return "Invalid expiry"
        return when { date < today -> "Expired · $expires"; date == today -> "Expires today"; else -> "Expires $expires" }
    }
}
@Serializable
data class BudgetExpense(val id: String = UUID.randomUUID().toString(), val label: String, val minor: Long) {
    fun checked(): BudgetExpense { validId(id); validTitle(label); require(minor in 1..Money.MAX_MINOR) { "Enter a positive amount" }; return this }
}
@Serializable
data class ProductionBudget(val id: String = UUID.randomUUID().toString(), val title: String, val currency: String = "BDT",
    val limitMinor: Long, val expenses: List<BudgetExpense> = emptyList()) {
    fun checked(): ProductionBudget {
        validId(id); validTitle(title)
        require(currency.matches(Regex("[A-Z]{3}")) && limitMinor in 0..Money.MAX_MINOR && expenses.size <= 500) { "Invalid budget or currency label" }
        require(expenses.map { it.id }.distinct().size == expenses.size) { "Duplicate expense IDs" }
        expenses.forEach { it.checked() }; return copy(title = title.trim())
    }
    val spentMinor get() = expenses.sumOf { it.minor }
    val remainingMinor get() = limitMinor - spentMinor
    fun csv(): String = buildString {
        append("Project,Currency,Item,Amount\r\n")
        expenses.forEach { append(listOf(title, currency, it.label, Money.format(it.minor)).joinToString(",") { s -> ToolText.csvCell(s) }); append("\r\n") }
        append(listOf(title, currency, "TOTAL", Money.format(spentMinor)).joinToString(",") { ToolText.csvCell(it) }); append("\r\n")
    }
}
object Money {
    const val MAX_MINOR = 99999999999L
    fun parse(text: String): Long {
        require(text.trim().matches(Regex("[0-9]{1,9}(\\.[0-9]{1,2})?"))) { "Use an amount with at most two decimal places, without commas" }
        return BigDecimal(text.trim()).movePointRight(2).longValueExact().also { require(it in 0..MAX_MINOR) }
    }
    fun format(minor: Long): String = BigDecimal.valueOf(minor, 2).toPlainString()
}
object ToolText {
    /** Protect spreadsheet exports from formula injection, in addition to quoting commas/newlines. */
    fun csvCell(text: String): String {
        val safe = if (text.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
        return "\"${safe.replace("\"", "\"\"")}\""
    }
    fun time(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1000
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    }
}

data class VideoCitation(val title: String, val creator: String, val source: String, val year: String = "", val timestamp: String = "", val accessed: String = LocalDate.now().toString()) {
    fun render(style: String): String {
        validTitle(title)
        val uri = java.net.URI(source.trim())
        require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null) { "Enter a public HTTP(S) source URL without credentials" }
        require(source.length <= 2000 && creator.length <= 300) { "Citation fields are too long" }
        require(year.isBlank() || year.matches(Regex("[12][0-9]{3}"))) { "Use a four-digit publication year" }
        require(timestamp.isBlank() || timestamp.matches(Regex("[0-9]{1,3}:[0-5][0-9]:[0-5][0-9]"))) { "Timestamp format is HH:MM:SS" }
        LocalDate.parse(accessed)
        val author = creator.trim().ifBlank { "Unknown creator" }
        val at = timestamp.takeIf { it.isNotBlank() }?.let { " (at $it)" }.orEmpty()
        return when (style) {
            "APA-style" -> "$author. (${year.ifBlank { "n.d." }}). ${title.trim()} [Video]. ${source.trim()}$at"
            "Markdown" -> {
                val label = title.trim().replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]").replace("\n", " ")
                val link = uri.toASCIIString().replace("(", "%28").replace(")", "%29").replace(">", "%3E")
                "[$label](<$link>) — $author$at. Accessed $accessed."
            }
            else -> "${title.trim()} — $author${if (year.isBlank()) "" else " ($year)"}$at\n${source.trim()}\nAccessed $accessed"
        }
    }
}

/** Small text layouts prevent a long script at large type sizes exceeding Android layout limits. */
object PrompterChunks {
    fun split(text: String, limit: Int = 1000): List<String> {
        require(limit in 100..2000)
        val result = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + limit, text.length)
            if (end < text.length) {
                val space = text.lastIndexOf(' ', end - 1)
                if (space >= start + limit / 2) end = space + 1
                if (end > start && Character.isHighSurrogate(text[end - 1])) end--
            }
            result += text.substring(start, end)
            start = end
        }
        return result
    }
}
