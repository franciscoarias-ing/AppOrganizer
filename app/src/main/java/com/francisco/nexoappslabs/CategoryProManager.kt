package com.francisco.nexoappslabs

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object CategoryProManager {

    private const val PREFS = "category_pro_prefs"
    private const val KEY_ORDER = "category_order_v2"
    private const val KEY_RENAMES = "category_renames_v2"
    private const val KEY_HIDDEN = "category_hidden_v2"
    private const val KEY_CUSTOM = "category_custom_v2"

    enum class Type { AUTO, CUSTOM }

    data class CategoryUiModel(
        val id: String,
        val originalName: String,
        val displayName: String,
        val apps: List<InstalledApp>,
        val type: Type
    ) {
        val isCustom: Boolean get() = type == Type.CUSTOM
    }

    data class CustomCategory(
        val id: String,
        val name: String,
        val packageNames: List<String>
    )

    private data class PrefSnapshot(
        val order: List<String>,
        val renames: Map<String, String>,
        val hidden: Set<String>,
        val custom: List<CustomCategory>
    )

    @Volatile
    private var snapshotCache: PrefSnapshot? = null

    private fun snapshot(context: Context): PrefSnapshot {
        return snapshotCache ?: PrefSnapshot(
            order = readOrder(context),
            renames = readRenameMap(context),
            hidden = readHiddenIds(context),
            custom = readCustomCategories(context)
        ).also { snapshotCache = it }
    }

    private fun invalidateSnapshot() {
        snapshotCache = null
    }

    fun getVisibleCategories(context: Context, allApps: List<InstalledApp>): MutableList<CategoryUiModel> {
        val appContext = context.applicationContext
        val snapshot = snapshot(appContext)
        val renameMap = snapshot.renames
        val hidden = snapshot.hidden
        val custom = snapshot.custom
        val byPackage = allApps.associateBy { it.packageName }

        val autoModels = CategorySuggestionEngine
            .categorizeApps(allApps, appContext)
            .filter { it.apps.isNotEmpty() }
            .map { category ->
                val id = autoId(category.name)
                CategoryUiModel(
                    id = id,
                    originalName = category.name,
                    displayName = renameMap[id]?.takeIf { it.isNotBlank() } ?: category.name,
                    apps = category.apps,
                    type = Type.AUTO
                )
            }
            .filterNot { it.id in hidden }

        val customModels = custom.map { category ->
            val apps = category.packageNames.mapNotNull { byPackage[it] }
            CategoryUiModel(
                id = category.id,
                originalName = category.name,
                displayName = renameMap[category.id]?.takeIf { it.isNotBlank() } ?: category.name,
                apps = apps,
                type = Type.CUSTOM
            )
        }

        val combined = autoModels + customModels
        val order = snapshot.order
        val index = order.withIndex().associate { it.value to it.index }

        return combined
            .sortedWith(
                compareBy<CategoryUiModel> { index[it.id] ?: Int.MAX_VALUE }
                    .thenBy { if (it.type == Type.CUSTOM) 0 else 1 }
                    .thenBy { it.displayName.lowercase() }
            )
            .toMutableList()
    }

    fun saveOrder(context: Context, ids: List<String>) {
        prefs(context).edit().putString(KEY_ORDER, JSONArray(ids).toString()).apply()
        invalidateSnapshot()
    }

    fun renameCategory(context: Context, id: String, newName: String) {
        val value = newName.trim()
        val current = getRenameMap(context).toMutableMap()
        if (value.isBlank()) return
        current[id] = value
        prefs(context).edit().putString(KEY_RENAMES, mapToJson(current).toString()).apply()
        invalidateSnapshot()

        if (id.startsWith("custom:")) {
            val updated = getCustomCategories(context).map { custom ->
                if (custom.id == id) custom.copy(name = value) else custom
            }
            saveCustomCategories(context, updated)
        }
    }

    fun createCustomCategory(context: Context, name: String, packageNames: List<String>): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return false
        val existingNames = getVisibleCategories(context, AppRepository.getAppsFast(context))
            .map { AppSearchEngine.normalize(it.displayName) }
            .toSet()
        if (AppSearchEngine.normalize(cleanName) in existingNames) return false

        val custom = CustomCategory(
            id = "custom:${UUID.randomUUID()}",
            name = cleanName,
            packageNames = packageNames.distinct()
        )
        val list = getCustomCategories(context).toMutableList()
        val order = getOrder(context).toMutableList()
        list.add(custom)
        order.add(custom.id)
        saveCustomCategories(context, list)
        saveOrder(context, order)
        invalidateSnapshot()
        return true
    }

    fun updateCustomCategoryApps(context: Context, id: String, packageNames: List<String>) {
        val updated = getCustomCategories(context).map { custom ->
            if (custom.id == id) custom.copy(packageNames = packageNames.distinct()) else custom
        }
        saveCustomCategories(context, updated)
        invalidateSnapshot()
    }

    fun deleteOrHide(context: Context, category: CategoryUiModel) {
        val updatedOrder = getOrder(context).filterNot { it == category.id }
        if (category.type == Type.CUSTOM) {
            saveCustomCategories(context, getCustomCategories(context).filterNot { it.id == category.id })
            val renames = getRenameMap(context).toMutableMap().apply { remove(category.id) }
            prefs(context).edit().putString(KEY_RENAMES, mapToJson(renames).toString()).apply()
        } else {
            val hidden = getHiddenIds(context).toMutableSet()
            hidden.add(category.id)
            prefs(context).edit().putString(KEY_HIDDEN, JSONArray(hidden.toList()).toString()).apply()
        }
        saveOrder(context, updatedOrder)
        invalidateSnapshot()
    }

    fun resetAll(context: Context) {
        prefs(context).edit()
            .remove(KEY_ORDER)
            .remove(KEY_RENAMES)
            .remove(KEY_HIDDEN)
            .remove(KEY_CUSTOM)
            .apply()
        invalidateSnapshot()
    }

    fun autoId(name: String): String = "auto:${AppSearchEngine.normalize(name)}"

    private fun mapToJson(values: Map<String, String>): JSONObject {
        val json = JSONObject()
        values.forEach { (key, value) -> json.put(key, value) }
        return json
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readOrder(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_ORDER, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { array.getString(it) }
        }.getOrDefault(emptyList())
    }

    private fun readHiddenIds(context: Context): Set<String> {
        val raw = prefs(context).getString(KEY_HIDDEN, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { array.getString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun readRenameMap(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_RENAMES, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { key -> json.getString(key) }
        }.getOrDefault(emptyMap())
    }

    private fun readCustomCategories(context: Context): List<CustomCategory> {
        val raw = prefs(context).getString(KEY_CUSTOM, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val packages = item.optJSONArray("packages") ?: JSONArray()
                CustomCategory(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    packageNames = List(packages.length()) { packages.getString(it) }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun getOrder(context: Context): List<String> = snapshot(context).order

    private fun getHiddenIds(context: Context): Set<String> = snapshot(context).hidden

    private fun getRenameMap(context: Context): Map<String, String> = snapshot(context).renames

    fun getCustomCategories(context: Context): List<CustomCategory> = snapshot(context).custom

    private fun saveCustomCategories(context: Context, categories: List<CustomCategory>) {
        val array = JSONArray()
        categories.forEach { category ->
            array.put(JSONObject().apply {
                put("id", category.id)
                put("name", category.name)
                put("packages", JSONArray(category.packageNames))
            })
        }
        prefs(context).edit().putString(KEY_CUSTOM, array.toString()).apply()
        invalidateSnapshot()
    }
}
