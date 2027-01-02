package com.example.data

import android.content.Context
import com.example.audio.EnergyGoal
import com.example.audio.SortDirection
import com.example.audio.SortPreference
import com.example.audio.TrackSortField

/**
 * Lightweight local persistence for library sort order, duplicate grouping, and suggestion energy goal.
 */
class SortPreferencesStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences("decklab_library_prefs", Context.MODE_PRIVATE)

  fun loadSortPreference(): SortPreference {
    val primary = prefs.getString(KEY_PRIMARY, null)?.let { name ->
      runCatching { TrackSortField.valueOf(name) }.getOrNull()
    } ?: TrackSortField.TITLE
    val primaryDir = prefs.getString(KEY_PRIMARY_DIR, null)?.let { name ->
      runCatching { SortDirection.valueOf(name) }.getOrNull()
    } ?: SortDirection.ASC
    val secondary = prefs.getString(KEY_SECONDARY, null)?.takeIf { it.isNotEmpty() }?.let { name ->
      runCatching { TrackSortField.valueOf(name) }.getOrNull()
    }
    val secondaryDir = prefs.getString(KEY_SECONDARY_DIR, null)?.let { name ->
      runCatching { SortDirection.valueOf(name) }.getOrNull()
    } ?: SortDirection.ASC
    val groupDuplicates = prefs.getBoolean(KEY_GROUP_DUPES, true)
    return SortPreference(
      primary = primary,
      primaryDirection = primaryDir,
      secondary = secondary,
      secondaryDirection = secondaryDir,
      groupDuplicates = groupDuplicates,
    )
  }

  fun saveSortPreference(pref: SortPreference) {
    prefs.edit()
      .putString(KEY_PRIMARY, pref.primary.name)
      .putString(KEY_PRIMARY_DIR, pref.primaryDirection.name)
      .putString(KEY_SECONDARY, pref.secondary?.name ?: "")
      .putString(KEY_SECONDARY_DIR, pref.secondaryDirection.name)
      .putBoolean(KEY_GROUP_DUPES, pref.groupDuplicates)
      .apply()
  }

  fun loadEnergyGoal(): EnergyGoal {
    val raw = prefs.getString(KEY_ENERGY_GOAL, null) ?: return EnergyGoal.KEEP
    return runCatching { EnergyGoal.valueOf(raw) }.getOrDefault(EnergyGoal.KEEP)
  }

  fun saveEnergyGoal(goal: EnergyGoal) {
    prefs.edit().putString(KEY_ENERGY_GOAL, goal.name).apply()
  }

  companion object {
    private const val KEY_PRIMARY = "sort_primary"
    private const val KEY_PRIMARY_DIR = "sort_primary_dir"
    private const val KEY_SECONDARY = "sort_secondary"
    private const val KEY_SECONDARY_DIR = "sort_secondary_dir"
    private const val KEY_GROUP_DUPES = "group_duplicates"
    private const val KEY_ENERGY_GOAL = "energy_goal"
  }
}
