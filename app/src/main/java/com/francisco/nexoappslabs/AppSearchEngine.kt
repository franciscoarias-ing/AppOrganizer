package com.francisco.nexoappslabs

import java.text.Normalizer
import java.util.Locale

/**
 * Motor de búsqueda reusable para Home, Compact y futuras vistas.
 * Evita normalizar y ordenar la lista completa en cada tecla.
 */
object AppSearchEngine {

    private data class CacheKey(
        val size: Int,
        val signature: Int
    )

    data class SearchEntry(
        val app: InstalledApp,
        val normalizedName: String,
        val normalizedPackage: String
    )

    @Volatile
    private var lastKey: CacheKey? = null

    @Volatile
    private var lastEntries: List<SearchEntry> = emptyList()

    fun search(apps: List<InstalledApp>, rawQuery: String): List<InstalledApp> {
        val entries = entriesFor(apps)
        val query = normalize(rawQuery.trim())
        if (query.isBlank()) return entries.map { it.app }

        val tokens = query.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return entries.map { it.app }

        return entries
            .asSequence()
            .mapNotNull { entry ->
                val matches = tokens.all { token ->
                    entry.normalizedName.contains(token) || entry.normalizedPackage.contains(token)
                }
                if (!matches) return@mapNotNull null

                val score = score(entry, query, tokens)
                score to entry.app
            }
            .sortedWith(
                compareBy<Pair<Int, InstalledApp>> { it.first }
                    .thenBy { it.second.name.lowercase(Locale.ROOT) }
            )
            .map { it.second }
            .toList()
    }

    fun invalidate() {
        lastKey = null
        lastEntries = emptyList()
    }

    private fun entriesFor(apps: List<InstalledApp>): List<SearchEntry> {
        val key = CacheKey(
            size = apps.size,
            signature = apps.fold(17) { acc, app -> 31 * acc + app.packageName.hashCode() }
        )

        val cachedKey = lastKey
        if (cachedKey == key && lastEntries.isNotEmpty()) return lastEntries

        val entries = apps
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .map { app ->
                SearchEntry(
                    app = app,
                    normalizedName = normalize(app.name),
                    normalizedPackage = normalize(app.packageName)
                )
            }

        lastKey = key
        lastEntries = entries
        return entries
    }

    private fun score(entry: SearchEntry, query: String, tokens: List<String>): Int {
        val name = entry.normalizedName
        return when {
            name == query -> 0
            name.startsWith(query) -> 1
            tokens.all { token -> name.split(' ').any { it.startsWith(token) } } -> 2
            name.contains(query) -> 3
            else -> 4
        }
    }

    fun normalize(value: String): String {
        val lower = value.lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
        return decomposed
            .replace("\\p{Mn}+".toRegex(), "")
            .replace("[^a-z0-9. ]".toRegex(), " ")
            .replace("\\s+".toRegex(), " ")
            .trim()
    }
}
