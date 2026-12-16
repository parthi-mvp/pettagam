package com.pettagam.app.catalog

import com.pettagam.app.App

// Read from assets/material_symbols.txt on first use (4,000 lines), then kept.
private val symbols: List<SymbolEntry> by lazy { parseSymbols(App.ctx.assets.open("material_symbols.txt").bufferedReader().use { it.readText() }.trimEnd()) }
private val byName by lazy { symbolLookup(symbols) }

/** The glyph for any official Material Symbols name (aliases too), or null if the font doesn't have it. */
fun symbolCodepoint(name: String): Int? = byName[name]?.cp

/** Icons for the picker: popular ones for an empty search, else the best matches. */
fun findSymbols(query: String, limit: Int = 48) = searchSymbols(symbols, query, limit)

fun SYMBOL_COUNT() = symbols.size
