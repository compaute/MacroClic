package fr.compaute.macroclic

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("macroclic", Context.MODE_PRIVATE)

    var delayMs: Int
        get() = sp.getInt("delay", 500)
        set(v) = sp.edit().putInt("delay", v).apply()
    var repeat: Int
        get() = sp.getInt("repeat", 0)
        set(v) = sp.edit().putInt("repeat", v).apply()
    var jitterMs: Int
        get() = sp.getInt("jitterMs", 0)
        set(v) = sp.edit().putInt("jitterMs", v).apply()
    var jitterPx: Int
        get() = sp.getInt("jitterPx", 0)
        set(v) = sp.edit().putInt("jitterPx", v).apply()
    var tapMs: Int
        get() = sp.getInt("tap", 50)
        set(v) = sp.edit().putInt("tap", v).apply()
    var swipeMs: Int
        get() = sp.getInt("swipe", 300)
        set(v) = sp.edit().putInt("swipe", v).apply()
    var barX: Int
        get() = sp.getInt("barX", 40)
        set(v) = sp.edit().putInt("barX", v).apply()
    var barY: Int
        get() = sp.getInt("barY", 200)
        set(v) = sp.edit().putInt("barY", v).apply()

    /** Format : "x,y;x,y,x2,y2;..." */
    fun saveSteps(list: List<List<Int>>) {
        sp.edit().putString("steps", list.joinToString(";") { it.joinToString(",") }).apply()
    }

    fun loadSteps(): List<List<Int>> {
        val raw = sp.getString("steps", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { part ->
            val nums = part.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (nums.size >= 2) nums else null
        }
    }
}
