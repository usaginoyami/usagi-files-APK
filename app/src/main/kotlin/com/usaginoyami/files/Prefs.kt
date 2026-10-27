package com.usaginoyami.files

import android.content.Context

/** Preferências salvas no aparelho (tema, ordem, grade, favoritos…). */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("usagi_files", Context.MODE_PRIVATE)

    var paletteIndex: Int
        get() = sp.getInt("palette", 0)
        set(v) = sp.edit().putInt("palette", v).apply()

    var grid: Boolean
        get() = sp.getBoolean("grid", false)
        set(v) = sp.edit().putBoolean("grid", v).apply()

    var sortOrdinal: Int
        get() = sp.getInt("sort", 0)
        set(v) = sp.edit().putInt("sort", v).apply()

    var ascending: Boolean
        get() = sp.getBoolean("ascending", true)
        set(v) = sp.edit().putBoolean("ascending", v).apply()

    var showHidden: Boolean
        get() = sp.getBoolean("hidden", false)
        set(v) = sp.edit().putBoolean("hidden", v).apply()

    /** Dias que um item fica na lixeira antes de sair sozinho. 0 = nunca. */
    var trashDays: Int
        get() = sp.getInt("trash_days", 30)
        set(v) = sp.edit().putInt("trash_days", v).apply()

    var dupMinSize: Long
        get() = sp.getLong("dup_min_size", 1L)
        set(v) = sp.edit().putLong("dup_min_size", v).apply()

    /** Regras do organizador (formato em [Organizer.encode]). */
    var organizeRules: String
        get() = sp.getString("organize_rules", "").orEmpty()
        set(v) = sp.edit().putString("organize_rules", v).apply()

    var favorites: List<String>
        get() = sp.getString("favorites", "").orEmpty().split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("favorites", v.joinToString("\n")).apply()
}
