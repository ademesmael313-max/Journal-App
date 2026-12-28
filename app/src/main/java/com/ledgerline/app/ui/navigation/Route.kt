package com.ledgerline.app.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose routes for Ledgerline.
 */
sealed interface Route {
    @Serializable
    data object Today : Route

    @Serializable
    data object Journal : Route

    @Serializable
    data object Insights : Route

    @Serializable
    data object Playbook : Route

    @Serializable
    data class AddTrade(val tradeId: Long? = null) : Route

    @Serializable
    data class TradeDetail(val tradeId: Long) : Route

    @Serializable
    data class SetupDetail(val setupId: Long) : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data object StreakDetail : Route

    /** Add or edit a missed trade; null id = create, date/time defaults to now. */
    @Serializable
    data class MissedTrade(val missedTradeId: Long? = null) : Route

    @Serializable
    data class MissedTradeDetail(val missedTradeId: Long) : Route

    /** Trade Replay story; weekQueue replays all unreviewed trades of the week. */
    @Serializable
    data class TradeReplay(val tradeId: Long? = null, val weekQueue: Boolean = false) : Route

    /** P&L calendar: daily realized P&L by exit day, opened from Insights. */
    @Serializable
    data object PnlCalendar : Route

    /** Session tracker: 24-hour dial, session cards, per-session performance. */
    @Serializable
    data object SessionTracker : Route

    /** One market session in detail (sessionId = SessionId.name). */
    @Serializable
    data class SessionDetail(val sessionId: String) : Route
}
