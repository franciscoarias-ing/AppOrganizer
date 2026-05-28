package com.francisco.nexoappslabs

import android.content.Context
import android.net.Uri

/**
 * Personalización ligera de categorías.
 *
 * Nivel 1: orden manual de categorías.
 * Nivel 2: nombres visibles personalizados.
 *
 * Se conserva el nombre original como llave interna para no romper el motor automático
 * de categorización ni los widgets existentes.
 */
object CategoryCustomizationManager {

    private const val PREFS = "category_customization_prefs"
    private const val KEY_ORDER = "category_order"
    private const val KEY_RENAMES = "category_renames"

    data class EditableCategory(
        val originalName: String,
        var displayName: String,
        val appCount: Int
    )

    fun applyCustomizations(
        context: Context,
        categories: List<AppCategory>
    ): List<AppCategory> {
        val order = getSavedOrder(context)
        val renameMap = getRenameMap(context)
        val orderIndex = order.withIndex().associate { it.value to it.index }

        return categories
            .sortedWith(
                compareBy<AppCategory> { orderIndex[it.name] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
            .map { category ->
                category.copy(name = renameMap[category.name]?.takeIf { it.isNotBlank() } ?: category.name)
            }
    }

    fun buildEditableItems(
        context: Context,
        rawCategories: List<AppCategory>
    ): MutableList<EditableCategory> {
        val order = getSavedOrder(context)
        val renameMap = getRenameMap(context)
        val orderIndex = order.withIndex().associate { it.value to it.index }

        return rawCategories
            .sortedWith(
                compareBy<AppCategory> { orderIndex[it.name] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
            .map { category ->
                EditableCategory(
                    originalName = category.name,
                    displayName = renameMap[category.name]?.takeIf { it.isNotBlank() } ?: category.name,
                    appCount = category.apps.size
                )
            }
            .toMutableList()
    }

    fun save(
        context: Context,
        items: List<EditableCategory>
    ) {
        val orderValue = items.joinToString("|") { Uri.encode(it.originalName) }
        val renameValue = items
            .filter { it.displayName.isNotBlank() && it.displayName != it.originalName }
            .joinToString("\n") {
                "${Uri.encode(it.originalName)}=${Uri.encode(it.displayName.trim())}"
            }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORDER, orderValue)
            .putString(KEY_RENAMES, renameValue)
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ORDER)
            .remove(KEY_RENAMES)
            .apply()
    }

    private fun getSavedOrder(context: Context): List<String> {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ORDER, null)
            ?.split("|")
            ?.mapNotNull { Uri.decode(it).takeIf { decoded -> decoded.isNotBlank() } }
            .orEmpty()
    }

    private fun getRenameMap(context: Context): Map<String, String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RENAMES, null)
            .orEmpty()

        if (raw.isBlank()) return emptyMap()

        return raw.lineSequence()
            .mapNotNull { line ->
                val index = line.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val key = Uri.decode(line.substring(0, index))
                val value = Uri.decode(line.substring(index + 1))
                if (key.isBlank() || value.isBlank()) null else key to value
            }
            .toMap()
    }
}
