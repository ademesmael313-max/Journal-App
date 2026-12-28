package com.ledgerline.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate

@Entity(tableName = "daily_reviews")
data class DailyReviewEntity(
    @PrimaryKey
    val date: LocalDate,
    val mood: DailyMood = DailyMood.CALM,
    @ColumnInfo(name = "discipline_score")
    val disciplineScore: Int = 3,
    val lesson: String = "",
    @ColumnInfo(name = "pre_market_checklist")
    val preMarketChecklist: List<String> = emptyList(),
    /** Manually flagged high-impact news day (P&L calendar marker). The app is offline, so the trader sets this themselves. */
    @ColumnInfo(name = "high_impact_news")
    val highImpactNews: Boolean = false,
)
