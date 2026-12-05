package dev.geminilimit.widget

import android.content.Context

/** Last known usage values, kept locally in SharedPreferences. Nothing leaves the phone. */
data class Usage(
    val fiveHour: Int = -1,
    val weekly: Int = -1,
    val fiveHourReset: String = "",
    val weeklyReset: String = "",
    val updatedAt: Long = 0L,
    val manual: Boolean = false,
    val error: String = "",
)

object UsageStore {
    private const val PREFS = "usage"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context, p: Provider): Usage {
        val s = prefs(ctx)
        val k = p.key
        return Usage(
            fiveHour = s.getInt("${k}_five", -1),
            weekly = s.getInt("${k}_week", -1),
            fiveHourReset = s.getString("${k}_fiveReset", "") ?: "",
            weeklyReset = s.getString("${k}_weekReset", "") ?: "",
            updatedAt = s.getLong("${k}_updated", 0L),
            manual = s.getBoolean("${k}_manual", false),
            error = s.getString("${k}_error", "") ?: "",
        )
    }

    fun save(ctx: Context, p: Provider, u: Usage) {
        val k = p.key
        prefs(ctx).edit()
            .putInt("${k}_five", u.fiveHour)
            .putInt("${k}_week", u.weekly)
            .putString("${k}_fiveReset", u.fiveHourReset)
            .putString("${k}_weekReset", u.weeklyReset)
            .putLong("${k}_updated", u.updatedAt)
            .putBoolean("${k}_manual", u.manual)
            .putString("${k}_error", u.error)
            .apply()
    }

    /** Keep the old numbers but record why the last refresh failed. */
    fun saveError(ctx: Context, p: Provider, message: String) {
        save(ctx, p, load(ctx, p).copy(error = message))
    }

    fun isEnabled(ctx: Context, p: Provider): Boolean = prefs(ctx).getBoolean("${p.key}_enabled", true)

    fun setEnabled(ctx: Context, p: Provider, on: Boolean) {
        prefs(ctx).edit().putBoolean("${p.key}_enabled", on).apply()
    }

    fun enabledProviders(ctx: Context): List<Provider> = Provider.entries.filter { isEnabled(ctx, it) }

    fun threshold(ctx: Context): Int = prefs(ctx).getInt("threshold", 80)

    fun setThreshold(ctx: Context, value: Int) {
        prefs(ctx).edit().putInt("threshold", value.coerceIn(1, 100)).apply()
    }

    /** Whether we already alerted for this window since it last dropped below the threshold. */
    fun wasAlerted(ctx: Context, p: Provider, window: String) =
        prefs(ctx).getBoolean("${p.key}_${window}_alerted", false)

    fun setAlerted(ctx: Context, p: Provider, window: String, value: Boolean) {
        prefs(ctx).edit().putBoolean("${p.key}_${window}_alerted", value).apply()
    }
}
