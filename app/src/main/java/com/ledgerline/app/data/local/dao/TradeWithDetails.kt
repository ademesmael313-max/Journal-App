package com.ledgerline.app.data.local.dao

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation
import com.ledgerline.app.data.local.entity.ScreenshotEntity
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagEntity
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeTagCrossRef

data class TradeWithDetails(
    @Embedded
    val trade: TradeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "trade_id",
    )
    val executions: List<TradeExecutionEntity> = emptyList(),
    @Relation(
        parentColumn = "setup_id",
        entityColumn = "id",
    )
    val setup: SetupEntity? = null,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = TradeTagCrossRef::class,
            parentColumn = "trade_id",
            entityColumn = "tag_id",
        ),
    )
    val tags: List<TagEntity> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "trade_id",
    )
    val screenshots: List<ScreenshotEntity> = emptyList(),
)
