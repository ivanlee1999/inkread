package me.ash.reader.domain.model.feed

/** Null storage preserves the pre-existing full-content/browser presets without a new fetch. */
enum class SubscriptionDisplayMode(val value: String) {
    LOCAL("local"), SERVER("server"), ORIGINAL("original");

    companion object {
        fun fromStored(value: String?): SubscriptionDisplayMode? = entries.firstOrNull { it.value == value }
    }
}

/** Browser launch uses the existing flag, not a fourth persisted display mode. */
enum class SubscriptionChoice(val mode: SubscriptionDisplayMode?) {
    SERVER(SubscriptionDisplayMode.SERVER),
    ORIGINAL(SubscriptionDisplayMode.ORIGINAL),
    FULL(SubscriptionDisplayMode.LOCAL),
    BROWSER(null);

    companion object {
        fun current(
            supportsServer: Boolean,
            mode: SubscriptionDisplayMode?,
            fullContent: Boolean = false,
            browser: Boolean = false,
        ): SubscriptionChoice = when {
            browser -> BROWSER
            mode == SubscriptionDisplayMode.LOCAL || mode == null && fullContent -> FULL
            mode == SubscriptionDisplayMode.ORIGINAL || !supportsServer -> ORIGINAL
            else -> SERVER
        }
    }
}
