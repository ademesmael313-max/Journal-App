package com.ledgerline.app.data.local.entity

enum class AssetClass {
    FOREX,
    CRYPTO,
    STOCKS,
    FUTURES,
}

enum class TradeDirection(val sign: Int) {
    LONG(1),
    SHORT(-1),
}

enum class TradeStatus {
    PLANNED,
    OPEN,
    CLOSED,
}

enum class ExecutionType {
    ENTRY,
    EXIT,
}

enum class TagCategory {
    EMOTION,
    MISTAKE,
    MARKET_CONDITION,
}

enum class ScreenshotStage {
    BEFORE,
    DURING,
    AFTER,
    EXAMPLE,
}

enum class DailyMood {
    CALM,
    FOCUSED,
    ANXIOUS,
    FRUSTRATED,
    TIRED,
}

enum class MissedReason(
    val label: String,
    /** True when skipping was the disciplined choice (daily limit), not hesitation. */
    val isDiscipline: Boolean = false,
) {
    HESITATION("Hesitation"),
    FEAR_AFTER_LOSS("Fear after a loss"),
    AWAY_FROM_SCREEN("Away from screen"),
    DAILY_LIMIT_REACHED("Daily limit reached", isDiscipline = true),
    UNSURE_RULES("Unsure about rules"),
    OTHER("Other"),
}

enum class MissedOutcome(val label: String) {
    HIT_TARGET("Hit target"),
    HIT_STOP("Hit stop"),
    NEITHER("Neither"),
    UNKNOWN("Unknown"),
}
