package dev.geminilimit.widget

/** Each service the widget can track. Both are read from the same pages you see in a browser. */
enum class Provider(
    val key: String,
    val label: String,
    /** Page opened in LoginActivity. */
    val loginUrl: String,
    /** Page loaded off-screen to read usage. */
    val usageUrl: String,
) {
    GEMINI("gemini", "Gemini", "https://gemini.google.com/usage", "https://gemini.google.com/usage"),
    CLAUDE("claude", "Claude", "https://claude.ai/login", "https://claude.ai/settings/usage");

    val extractJs: String
        get() = when (this) {
            GEMINI -> Scripts.GEMINI
            CLAUDE -> Scripts.CLAUDE
        }

    fun isLoginUrl(url: String): Boolean = when (this) {
        GEMINI -> url.contains("accounts.google.com")
        CLAUDE -> Regex("claude\\.ai/login").containsMatchIn(url)
    }

    companion object {
        fun fromKey(key: String?): Provider = entries.firstOrNull { it.key == key } ?: GEMINI
    }
}
