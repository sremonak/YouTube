package com.vidora.app

import com.vidora.app.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class OfflineCreatorToolsTest {
    @Test fun amountsUseExactMinorUnitsAndNeverRoundSilentFractions() {
        assertEquals(10L, Money.parse("0.10")); assertEquals(20L, Money.parse("0.2"))
        assertEquals("0.30", Money.format(Money.parse("0.10") + Money.parse("0.20")))
        assertEquals(Money.MAX_MINOR, Money.parse("999999999.99"))
        listOf("-1", "1.001", "1e3", "1,000", "NaN", "1000000000", "", ".2").forEach { assertTrue(it, runCatching { Money.parse(it) }.isFailure) }
    }
    @Test fun budgetsTrackOverspendWithoutChangingCurrencyOrLosingPrecision() {
        val p = ProductionBudget(title = "Film", limitMinor = 100, expenses = listOf(BudgetExpense(label = "Mic", minor = 70), BudgetExpense(label = "Bus", minor = 50))).checked()
        assertEquals(120L, p.spentMinor); assertEquals(-20L, p.remainingMinor); assertEquals("BDT", p.currency)
        assertTrue(runCatching { p.copy(expenses = listOf(BudgetExpense(label = "No", minor = 0))).checked() }.isFailure)
        assertTrue(runCatching { p.copy(currency = "bad").checked() }.isFailure)
    }
    @Test fun csvEscapesQuotesNewlinesAndFormulaPrefixes() {
        assertEquals("\"' =1+1\"", ToolText.csvCell(" =1+1"))
        assertEquals("\"A, \"\"B\"\"\nC\"", ToolText.csvCell("A, \"B\"\nC"))
        val p = ProductionBudget(title = "@Film", limitMinor = 100, expenses = listOf(BudgetExpense(label = "=HYPERLINK(1)", minor = 5)))
        assertTrue(p.csv().contains("'@Film")); assertTrue(p.csv().contains("'=HYPERLINK")); assertTrue(p.csv().contains("0.05"))
    }
    @Test fun toolsRoundTripThroughLibraryAndSnapshotWithoutIntroducingCredentials() {
        val tools = CreatorToolsData(scripts = listOf(PrompterScript(title = "Opening", text = "Hello")),
            journal = listOf(VideoJournalEntry(title = "Day one", date = "2026-11-21", mediaUri = "content://local/doc/1")),
            licences = listOf(MediaLicence(title = "Music", terms = "Written permission", expires = "2027-01-01")),
            budgets = listOf(ProductionBudget(title = "Shoot", limitMinor = 20000)))
        val data = LibraryData(creatorTools = tools.checked())
        assertEquals(data, Json.decodeFromString(LibraryData.serializer(), Json.encodeToString(LibraryData.serializer(), data)))
        assertEquals(data, SnapshotCodec.preview(SnapshotCodec.encode(data)).snapshot.library)
        assertTrue(SnapshotCodec.preview(SnapshotCodec.encode(data)).summary.contains("1 scripts"))
        assertEquals(CreatorToolsData(), Json.decodeFromString(LibraryData.serializer(), "{}").creatorTools)
    }
    @Test fun invalidDatesUnsafeAttachmentsDuplicatesAndOversizedScriptsAreRejected() {
        assertTrue(runCatching { VideoJournalEntry(title = "Bad", date = "2026-02-30").checked() }.isFailure)
        assertTrue(runCatching { VideoJournalEntry(title = "Bad", date = "2026-11-21", mediaUri = "https://example.org/video").checked() }.isFailure)
        assertTrue(runCatching { PrompterScript(title = "Long", text = "x".repeat(50001)).checked() }.isFailure)
        val script = PrompterScript(title = "A", text = "Script")
        assertTrue(runCatching { CreatorToolsData(scripts = listOf(script, script)).checked() }.isFailure)
        assertTrue(runCatching { CreatorToolsData(scripts = (1..51).map { PrompterScript(title = "A", text = "B") }).checked() }.isFailure)
    }
    @Test fun licenceExpiryIsExplicitAndNeverClaimsPermissionsAreVerified() {
        val r = MediaLicence(title = "Clip", terms = "Owner email", expires = "2026-11-21")
        assertEquals("Expires today", r.status(LocalDate.of(2026, 11, 21)))
        assertEquals("Expired · 2026-11-21", r.status(LocalDate.of(2026, 11, 22)))
        assertEquals("No expiry recorded", r.copy(expires = "").status())
        assertTrue(runCatching { r.copy(expires = "tomorrow").checked() }.isFailure)
    }
    @Test fun citationsAreReviewableAndRejectCredentialsNonWebUrisAndBadTime() {
        val c = VideoCitation("Sample", "Author", "https://example.org/video", "2026", "01:02:03", "2026-11-21")
        assertTrue(c.render("APA-style").contains("Author. (2026). Sample [Video]."))
        assertTrue(c.render("Plain text").contains("01:02:03"))
        assertTrue(c.copy(title = "A [test]").render("Markdown").contains("A \\[test\\]"))
        listOf(c.copy(source = "file:///secret"), c.copy(source = "https://user:pass@example.org"), c.copy(timestamp = "00:99:00"), c.copy(year = "26")).forEach { assertTrue(runCatching { it.render("Plain text") }.isFailure) }
    }
    @Test fun longPrompterChunksRetainEveryCharacterAndKeepSurrogatesTogether() {
        val text = ("Read clearly. ".repeat(80) + "\uD83C\uDFB5").repeat(50).take(50000)
        val chunks = PrompterChunks.split(text)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { it.length <= 1000 })
        assertTrue(chunks.dropLast(1).none { Character.isHighSurrogate(it.last()) })
    }
    @Test fun invalidCreatorRecordsCannotPassSnapshotPreview() {
        val invalid = LibraryData(creatorTools = CreatorToolsData(journal = listOf(VideoJournalEntry(title = "bad", date = "yesterday"))))
        assertTrue(runCatching { SnapshotCodec.preview(SnapshotCodec.encode(invalid)) }.isFailure)
    }
}
