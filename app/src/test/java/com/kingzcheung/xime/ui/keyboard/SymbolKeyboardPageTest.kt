package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.data.SymbolCategory
import com.kingzcheung.xime.data.SymbolData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 符号面板初始分类页：中英态决定默认落在「中」还是「英」符号页。 */
class SymbolKeyboardPageTest {

    // 面板真实分类顺序：最近使用占位 + SymbolData.categories
    private val recent = SymbolCategory(name = "最近使用", id = "recentSymbols", symbols = emptyList())
    private val categories = listOf(recent) + SymbolData.categories

    @Test
    fun `中文输入态打开中文标点页`() {
        assertEquals(1, symbolInitialPage(categories, preferEnglish = false))
    }

    @Test
    fun `英文输入态打开英符号页`() {
        val englishPage = categories.indexOfFirst { it.id == "englishSymbols" }
        assertTrue(englishPage > 0)
        assertEquals(englishPage, symbolInitialPage(categories, preferEnglish = true))
    }

    @Test
    fun `英文输入态找不到英分类时回落中文标点页`() {
        val withoutEnglish = listOf(recent, SymbolData.categories.first())
        assertEquals(1, symbolInitialPage(withoutEnglish, preferEnglish = true))
    }

    @Test
    fun `内置分类首项为中文标点`() {
        assertEquals("punctuationSymbols", SymbolData.categories.first().id)
        assertEquals("englishSymbols", SymbolData.categories[1].id)
    }
}
