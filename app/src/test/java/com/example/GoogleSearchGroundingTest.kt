package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.SearchIntentDetector
import com.example.data.local.AiyaraDatabase
import com.example.data.model.ChatMessageEntity
import com.example.data.model.CitationCodec
import com.example.data.model.SourceCitation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleSearchGroundingTest {

    private lateinit var db: AiyaraDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AiyaraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `detects current India and world news queries across English Hindi and Marathi`() {
        assertTrue(SearchIntentDetector.needsLiveSearch("What are today's top news headlines in India?"))
        assertTrue(SearchIntentDetector.needsLiveSearch("Breaking world news today"))
        assertTrue(SearchIntentDetector.needsLiveSearch("आजच्या ताज्या बातम्या सांग"))
        assertTrue(SearchIntentDetector.needsLiveSearch("आज की भारत की ताजा खबर बताओ"))
        assertTrue(SearchIntentDetector.needsLiveSearch("Latest India cricket score today"))
        assertTrue(SearchIntentDetector.needsLiveSearch("Gold price in India right now"))
    }

    @Test
    fun `detects technology AI updates and factual verification questions`() {
        assertTrue(SearchIntentDetector.needsLiveSearch("Latest AI and technology news updates today"))
        assertTrue(SearchIntentDetector.needsLiveSearch("ISRO latest mission update"))
        assertTrue(SearchIntentDetector.needsLiveSearch("Who is the current Prime Minister of India?"))
        assertTrue(SearchIntentDetector.needsLiveSearch("नवीन तंत्रज्ञान अपडेट सांग"))
        assertTrue(SearchIntentDetector.needsLiveSearch("नई टेक्नोलॉजी की खबर बताओ"))
        assertTrue(SearchIntentDetector.needsLiveSearch("What happened in the budget announcement?"))
    }

    @Test
    fun `avoids unnecessary live search for casual chat and creative writing`() {
        assertFalse(SearchIntentDetector.needsLiveSearch("hi"))
        assertFalse(SearchIntentDetector.needsLiveSearch("Hello"))
        assertFalse(SearchIntentDetector.needsLiveSearch("How are you?"))
        assertFalse(SearchIntentDetector.needsLiveSearch("Who are you?"))
        assertFalse(SearchIntentDetector.needsLiveSearch("नमस्कार"))
        assertFalse(SearchIntentDetector.needsLiveSearch("नमस्ते"))
        assertFalse(SearchIntentDetector.needsLiveSearch("Write a poem about rain"))
        assertFalse(SearchIntentDetector.needsLiveSearch("Tell me a joke"))
    }

    @Test
    fun `citation codec preserves safe web URLs and rejects dangerous schemes`() {
        val mixed = listOf(
            SourceCitation("ISRO Official", "https://www.isro.gov.in/missions", "isro.gov.in"),
            SourceCitation("Bad JS", "javascript:alert(1)", "bad"),
            SourceCitation("Bad File", "file:///etc/passwd", "bad"),
            SourceCitation("Bad Data", "data:text/html,hi", "bad"),
            SourceCitation("BBC News", "https://www.bbc.com/news/world", "bbc.com")
        )
        val encoded = CitationCodec.encode(mixed)
        val decoded = CitationCodec.decode(encoded)

        assertEquals(2, decoded.size)
        assertEquals("https://www.isro.gov.in/missions", decoded[0].url)
        assertEquals("isro.gov.in", decoded[0].domain)
        assertEquals("https://www.bbc.com/news/world", decoded[1].url)
        assertEquals("isro.gov.in", CitationCodec.extractDomain("https://www.isro.gov.in/missions"))
    }

    @Test
    fun `sanitizes search entry point html and encodes google search suggestions safely`() {
        val unsafe = """
            <div onclick="steal()">
              <script>alert('xss')</script>
              <iframe src="https://evil.test"></iframe>
              <a href="javascript:void(0)">Bad</a>
              <a href="https://www.google.com/search?q=india+news">India News</a>
            </div>
        """.trimIndent()
        val clean = CitationCodec.sanitizeSearchEntryPointHtml(unsafe)

        assertFalse(clean.contains("<script", ignoreCase = true))
        assertFalse(clean.contains("<iframe", ignoreCase = true))
        assertFalse(clean.contains("onclick=", ignoreCase = true))
        assertFalse(clean.contains("javascript:", ignoreCase = true))
        assertTrue(clean.contains("https://www.google.com/search?q=india+news"))

        val suggestionUrl = CitationCodec.buildGoogleSearchUrl("ISRO Chandrayaan updates")
        assertTrue(suggestionUrl.startsWith("https://www.google.com/search?q="))
        assertTrue(suggestionUrl.contains("Chandrayaan"))
    }

    @Test
    fun `formats network and api errors clearly for users`() {
        val offlineMsg = SearchIntentDetector.formatFriendlyError(UnknownHostException("host"), usedSearch = true)
        assertTrue(offlineMsg.contains("No internet connection", ignoreCase = true))

        val ioMsg = SearchIntentDetector.formatFriendlyError(IOException("network error"), usedSearch = true)
        assertTrue(ioMsg.contains("No internet connection", ignoreCase = true))

        val unsupportedMsg = SearchIntentDetector.formatFriendlyError(
            IllegalStateException("HTTP 400: google_search tool unsupported"),
            usedSearch = true
        )
        assertTrue(unsupportedMsg.contains("unavailable", ignoreCase = true))
    }

    @Test
    fun `room persists grounding citations search queries and entry point html`() = runBlocking {
        val citations = listOf(
            SourceCitation("Press Information Bureau", "https://pib.gov.in/index.aspx", "pib.gov.in")
        )
        val queries = listOf("India tech news today", "ISRO updates")
        val entryHtml = "<a href=\"https://www.google.com/search?q=india+tech\">India Tech</a>"

        db.chatMessageDao().insert(
            ChatMessageEntity(
                text = "Here is the latest update from verified sources.",
                isFromUser = false,
                languageCode = "en",
                actionTag = "Live Search",
                actionSucceeded = true,
                citationsJson = CitationCodec.encode(citations),
                searchQueries = CitationCodec.encodeQueries(queries),
                usedWebSearch = true,
                searchEntryPointHtml = entryHtml,
                supportedClaimsCount = 3
            )
        )

        val saved = db.chatMessageDao().observeAll().first().single()
        assertTrue(saved.usedWebSearch)
        assertEquals(3, saved.supportedClaimsCount)
        assertEquals(entryHtml, saved.searchEntryPointHtml)
        assertEquals(1, CitationCodec.decode(saved.citationsJson).size)
        assertEquals(queries, CitationCodec.decodeQueries(saved.searchQueries))
    }
}
