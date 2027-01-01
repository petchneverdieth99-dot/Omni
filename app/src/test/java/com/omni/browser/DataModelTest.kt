package com.omni.browser

import com.omni.browser.data.Bookmark
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.TabGroup
import com.omni.browser.util.Translator
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM tests for the 2.0 data model and the small pure helpers. */
class DataModelTest {

    @Test
    fun bookmarkRoundTripKeepsFolderNicknameAndDescription() {
        val bookmark = Bookmark(
            id = "b1",
            url = "https://example.com/article",
            title = "Example",
            description = "An article worth keeping",
            nickname = "ex",
            folder = "Reading",
            createdAt = 1234L
        )
        val restored = Bookmark.fromJson(JSONObject(bookmark.toJson().toString()))
        assertEquals("Reading", restored.folder)
        assertEquals("ex", restored.nickname)
        assertEquals("An article worth keeping", restored.description)
        assertEquals(bookmark.url, restored.url)
        assertEquals(1234L, restored.createdAt)
    }

    @Test
    fun bookmarkSearchBlobCoversEverySearchableField() {
        val bookmark = Bookmark(
            url = "https://example.com",
            title = "Example",
            description = "notes here",
            nickname = "ex",
            folder = "Speed dial"
        )
        val blob = bookmark.searchBlob()
        assertTrue(blob.contains("example"))
        assertTrue(blob.contains("notes here"))
        assertTrue(blob.contains("ex"))
    }

    @Test
    fun missingFolderFallsBackToSpeedDial() {
        val json = JSONObject().put("url", "https://example.com").put("title", "Example")
        assertEquals("Speed dial", Bookmark.fromJson(json).folder)
    }

    @Test
    fun tabGroupRoundTripKeepsIncognitoFlag() {
        val group = TabGroup(
            id = "g1",
            name = "Incognito",
            color = 0xFF37474F.toInt(),
            locked = false,
            incognito = true,
            createdAt = 99L
        )
        val restored = TabGroup.fromJson(JSONObject(group.toJson().toString()))
        assertTrue(restored.incognito)
        assertEquals("Incognito", restored.name)
        assertEquals(0xFF37474F.toInt(), restored.color)
    }

    @Test
    fun normalGroupIsNotIncognito() {
        val group = TabGroup(id = "g2", name = "Home", color = 0xFF3D5AFE.toInt())
        assertFalse(group.incognito)
        assertFalse(TabGroup.fromJson(JSONObject(group.toJson().toString())).incognito)
    }

    @Test
    fun homeUrlIsRecognisedInBothSpellings() {
        assertTrue(SearchEngine.isHomeUrl("omni://home"))
        assertTrue(SearchEngine.isHomeUrl("omni://start"))
        assertFalse(SearchEngine.isHomeUrl("https://example.com"))
    }

    @Test
    fun searchUrlEncodesTheQuery() {
        val engine = SearchEngine.ALL.first()
        assertTrue(engine.searchUrl("hello world").contains("hello+world"))
        assertFalse(engine.searchUrl("hello world").contains(" "))
    }

    @Test
    fun searxAnswersAreMergedWithoutDuplicates() {
        val first = JSONObject("{\"results\":[{\"url\":\"https://example.com/a/\",\"title\":\"A\",\"score\":1.0,\"engines\":[\"google\"]},{\"url\":\"https://x.org/b\",\"title\":\"B\",\"score\":0.5,\"engines\":[\"bing\"]}],\"number_of_results\":10}")
        val second = JSONObject("{\"results\":[{\"url\":\"https://www.example.com/a\",\"title\":\"A2\",\"score\":0.7,\"engines\":[\"brave\"]}],\"number_of_results\":30}")
        val (label, merged) = com.omni.browser.browser.SearchPage.mergeResults(listOf("s1" to first, "s2" to second), 2)
        val items = merged.getJSONArray("results")
        assertEquals(2, items.length())
        assertEquals(30L, merged.getLong("number_of_results"))
        assertEquals("A", items.getJSONObject(0).getString("title"))
        assertEquals(2, items.getJSONObject(0).getJSONArray("engines").length())
        assertTrue(label.contains("2 of 2"))
    }

    @Test
    fun ownSearxServerAddressIsCheckedAndCleaned() {
        assertEquals("https://searx.example.org", com.omni.browser.browser.SearchPage.cleanServer(" https://searx.example.org/ "))
        assertEquals("", com.omni.browser.browser.SearchPage.cleanServer("http://searx.example.org"))
        assertEquals("", com.omni.browser.browser.SearchPage.cleanServer("https://bad host"))
        assertEquals("", com.omni.browser.browser.SearchPage.cleanServer(""))
    }

    @Test
    fun languageLabelsFallBackToTheCode() {
        assertEquals("Thai", Translator.labelFor("th"))
        assertEquals("xx", Translator.labelFor("xx"))
    }

    @Test
    fun bookmarkOrderSurvivesJson() {
        val bookmark = Bookmark(id = "b2", url = "https://example.com", title = "Example", order = 7L)
        val restored = Bookmark.fromJson(JSONObject(bookmark.toJson().toString()))
        assertEquals(7L, restored.order)
    }

    @Test
    fun manualSortUsesTheStoredOrder() {
        val first = Bookmark(id = "a", url = "https://a.example", title = "B title", order = 2L)
        val second = Bookmark(id = "b", url = "https://b.example", title = "A title", order = 1L)
        val manual = com.omni.browser.data.BookmarksRepository.applySort(
            listOf(first, second),
            com.omni.browser.data.UiPrefs.SORT_MANUAL
        )
        assertEquals(listOf("b", "a"), manual.map { it.id })
        val az = com.omni.browser.data.BookmarksRepository.applySort(
            listOf(first, second),
            com.omni.browser.data.UiPrefs.SORT_AZ
        )
        assertEquals(listOf("b", "a"), az.map { it.id })
        val za = com.omni.browser.data.BookmarksRepository.applySort(
            listOf(first, second),
            com.omni.browser.data.UiPrefs.SORT_ZA
        )
        assertEquals(listOf("a", "b"), za.map { it.id })
    }

    @Test
    fun nestedFolderPathsAreNormalised() {
        val repository = com.omni.browser.data.BookmarksRepository
        assertEquals("Work/Design/Logos", repository.normalizePath(" Work / Design /Logos "))
        assertEquals("Work/Design", repository.parentOf("Work/Design/Logos"))
        assertEquals("Logos", repository.labelOf("Work/Design/Logos"))
        assertEquals("", repository.parentOf("Work"))
    }
}
