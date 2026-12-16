package com.pettagam.app.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SymbolsTest {
  // Unit tests run from the module directory (app/).
  private val all = parseSymbols(File("src/main/assets/material_symbols.txt").readText().trimEnd())

  @Test fun theCataloguParsesIntoThousandsOfIconsWithValidCodepoints() {
    assertTrue(all.size > 3500)
    assertTrue(all.all { it.name.isNotEmpty() && it.cp > 0 })
  }

  @Test fun everyPopularIconExistsInTheFont() {
    val names = symbolLookup(all)
    assertEquals(emptyList<String>(), POPULAR_SYMBOLS.filter { it !in names })
  }

  @Test fun searchEmptyShowsPopularWordsFindIconsAliasesCount() {
    val popular = searchSymbols(all, "")
    assertTrue(popular.size > 50)
    assertEquals("no glyph twice (they are list keys)", popular.size, popular.map { it.name }.toSet().size)
    assertEquals("pets", searchSymbols(all, "pets")[0].name)
    assertTrue(searchSymbols(all, "gym").size + searchSymbols(all, "fitness").size > 0)
    assertTrue(searchSymbols(all, "restaurant").any { it.name == "restaurant" })
    assertEquals(emptyList<SymbolEntry>(), searchSymbols(all, "zzzz-nothing"))
  }

  @Test fun anAliasResolvesToTheShownNameOfTheSameGlyph() {
    val lookup = symbolLookup(all)
    assertEquals(lookup["shopping_cart"]?.name, lookup["local_grocery_store"]?.name)
    assertEquals("pets", lookup["pets"]?.name)
  }

  @Test fun everyDefaultCategoryIconExistsInTheFont() {
    val names = symbolLookup(all)
    val seeds = CATEGORY_CATALOG.map { it.icon }.filter { !it.startsWith("ms:") || it.substring(3) !in names }
    assertEquals("default categories need a valid ms: icon", emptyList<String>(), seeds)
  }

  @Test fun defaultCategoriesEachHaveTheirOwnIconStoredByItsShownName() {
    val lookup = symbolLookup(all)
    val icons = CATEGORY_CATALOG.map { it.icon }
    assertEquals("two default categories share an icon", icons.size, icons.toSet().size)
    val aliases = icons.filter { lookup[it.substring(3)]?.name != it.substring(3) }
    assertEquals("store the shown name, not an alias", emptyList<String>(), aliases)
  }
}
