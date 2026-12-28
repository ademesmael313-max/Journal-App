package com.ledgerline.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.local.entity.AssetClass
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TagEntity
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.data.repository.JournalRepository
import com.ledgerline.app.domain.calc.ExecutionInput
import com.ledgerline.app.domain.calc.TradeCalcInput
import com.ledgerline.app.domain.calc.TradeCalculator
import com.ledgerline.app.domain.calc.TradeMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject

data class ExecutionDraft(
    val localId: Int,
    val type: ExecutionType,
    val price: String = "",
    val quantity: String = "",
    val fee: String = "",
)

data class AddTradeUiState(
    val tradeId: Long? = null,
    val accountId: Long? = null,
    val symbol: String = "",
    val assetClass: AssetClass = AssetClass.STOCKS,
    val direction: TradeDirection = TradeDirection.LONG,
    val status: TradeStatus = TradeStatus.CLOSED,
    val plannedEntry: String = "",
    val initialStop: String = "",
    val target: String = "",
    val contractMultiplier: String = "1",
    val conversionRate: String = "1",
    val fees: String = "0",
    val timeframe: String = "",
    val notes: String = "",
    val executions: List<ExecutionDraft> = listOf(
        ExecutionDraft(localId = 1, type = ExecutionType.ENTRY),
        ExecutionDraft(localId = 2, type = ExecutionType.EXIT),
    ),
    val calcBalance: String = "10000",
    val calcRiskPercent: String = "1",
    val suggestedSize: BigDecimal? = null,
    val previewMetrics: TradeMetrics? = null,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
    val savedSuccessfully: Boolean = false,
    /** Playbook setups available for assignment, and the current pick (null = none). */
    val setups: List<SetupEntity> = emptyList(),
    val selectedSetupId: Long? = null,
    /** Indexes into the selected setup's rules that the trader confirmed. */
    val checkedRuleIndexes: Set<Int> = emptySet(),
    /** Tag library grouped by category, plus currently selected tag ids. */
    val tagsByCategory: Map<TagCategory, List<TagEntity>> = emptyMap(),
    val selectedTagIds: Set<Long> = emptySet(),
    /** Original timestamps of the trade being edited, preserved across saves. */
    val loadedOpenTime: Instant? = null,
    val loadedCloseTime: Instant? = null,
)

@HiltViewModel
class AddTradeViewModel @Inject constructor(
    private val repository: JournalRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddTradeUiState())
    val uiState: StateFlow<AddTradeUiState> = _uiState.asStateFlow()
    private var nextLocalId = 3
    private var loadedTradeId: Long? = null

    init {
        viewModelScope.launch { repository.ensureSeedTags() }
        viewModelScope.launch {
            repository.observeSetups().collect { setups ->
                _uiState.update { it.copy(setups = setups) }
            }
        }
        viewModelScope.launch {
            repository.observeTags().collect { tags ->
                _uiState.update { it.copy(tagsByCategory = tags.groupBy { tag -> tag.category }) }
            }
        }
    }

    fun loadTradeIfNeeded(tradeId: Long?) {
        if (tradeId == null || loadedTradeId == tradeId) return
        loadedTradeId = tradeId
        viewModelScope.launch {
            val details = repository.getTrade(tradeId) ?: return@launch
            val trade = details.trade
            val drafts = if (details.executions.isNotEmpty()) {
                details.executions.mapIndexed { idx, exec ->
                    ExecutionDraft(
                        localId = idx + 1,
                        type = exec.type,
                        price = exec.price.toPlainString(),
                        quantity = exec.quantity.toPlainString(),
                        fee = if (exec.fee.compareTo(BigDecimal.ZERO) == 0) "" else exec.fee.toPlainString(),
                    )
                }
            } else {
                listOf(
                    ExecutionDraft(localId = 1, type = ExecutionType.ENTRY),
                    ExecutionDraft(localId = 2, type = ExecutionType.EXIT),
                )
            }
            nextLocalId = drafts.size + 1
            val loadedSetup = trade.setupId?.let { repository.getSetup(it) }
            val restoredChecked: Set<Int> =
                if (trade.checklistTotal > 0 && trade.checklistMet >= trade.checklistTotal) {
                    loadedSetup?.rules?.indices?.toSet().orEmpty()
                } else {
                    emptySet()
                }
            _uiState.update {
                it.copy(
                    tradeId = trade.id,
                    accountId = trade.accountId,
                    symbol = trade.symbol,
                    assetClass = trade.assetClass,
                    direction = trade.direction,
                    status = trade.status,
                    plannedEntry = trade.plannedEntry?.toPlainString().orEmpty(),
                    initialStop = trade.initialStop?.toPlainString().orEmpty(),
                    target = trade.target?.toPlainString().orEmpty(),
                    contractMultiplier = trade.contractMultiplier.toPlainString(),
                    conversionRate = trade.conversionRate.toPlainString(),
                    fees = trade.fees.toPlainString(),
                    timeframe = trade.timeframe,
                    notes = trade.notes,
                    executions = drafts,
                    selectedSetupId = trade.setupId,
                    checkedRuleIndexes = restoredChecked,
                    selectedTagIds = details.tags.map { tag -> tag.id }.toSet(),
                    loadedOpenTime = trade.openTime,
                    loadedCloseTime = trade.closeTime,
                )
            }
            recomputePreview()
        }
    }

    fun updateSymbol(value: String) {
        _uiState.update { it.copy(symbol = value.uppercase(), errorMessage = null) }
    }

    fun updateAssetClass(value: AssetClass) {
        _uiState.update { it.copy(assetClass = value) }
    }

    fun updateDirection(value: TradeDirection) {
        _uiState.update { it.copy(direction = value) }
        recomputePreview()
    }

    fun updateStatus(value: TradeStatus) {
        _uiState.update { it.copy(status = value) }
    }

    fun updatePlannedEntry(value: String) {
        _uiState.update { it.copy(plannedEntry = value) }
        recomputePositionSize()
    }

    fun updateInitialStop(value: String) {
        _uiState.update { it.copy(initialStop = value) }
        recomputePreview()
        recomputePositionSize()
    }

    fun updateTarget(value: String) {
        _uiState.update { it.copy(target = value) }
    }

    fun updateMultiplier(value: String) {
        _uiState.update { it.copy(contractMultiplier = value) }
        recomputePreview()
        recomputePositionSize()
    }

    fun updateConversionRate(value: String) {
        _uiState.update { it.copy(conversionRate = value) }
        recomputePreview()
        recomputePositionSize()
    }

    fun updateFees(value: String) {
        _uiState.update { it.copy(fees = value) }
        recomputePreview()
    }

    fun updateTimeframe(value: String) {
        _uiState.update { it.copy(timeframe = value) }
    }

    fun updateNotes(value: String) {
        _uiState.update { it.copy(notes = value) }
    }

    fun selectSetup(setupId: Long?) {
        _uiState.update {
            it.copy(
                selectedSetupId = setupId,
                checkedRuleIndexes = emptySet(),
            )
        }
    }

    fun toggleRule(index: Int) {
        _uiState.update { state ->
            val updated = if (index in state.checkedRuleIndexes) {
                state.checkedRuleIndexes - index
            } else {
                state.checkedRuleIndexes + index
            }
            state.copy(checkedRuleIndexes = updated)
        }
    }

    fun toggleTag(tagId: Long) {
        _uiState.update { state ->
            val updated = if (tagId in state.selectedTagIds) {
                state.selectedTagIds - tagId
            } else {
                state.selectedTagIds + tagId
            }
            state.copy(selectedTagIds = updated)
        }
    }

    fun addTag(name: String, category: TagCategory) {
        viewModelScope.launch {
            val newId = repository.createTag(name, category)
            // Select the freshly created tag straight away; existing rows come
            // back through observeTags and may already be handled by the user.
            if (newId > 0) {
                _uiState.update { it.copy(selectedTagIds = it.selectedTagIds + newId) }
            }
        }
    }

    fun updateCalcBalance(value: String) {
        _uiState.update { it.copy(calcBalance = value) }
        recomputePositionSize()
    }

    fun updateCalcRiskPercent(value: String) {
        _uiState.update { it.copy(calcRiskPercent = value) }
        recomputePositionSize()
    }

    fun addExecution(type: ExecutionType) {
        val draft = ExecutionDraft(localId = nextLocalId++, type = type)
        _uiState.update { it.copy(executions = it.executions + draft) }
    }

    fun removeExecution(localId: Int) {
        _uiState.update { it.copy(executions = it.executions.filterNot { e -> e.localId == localId }) }
        recomputePreview()
    }

    fun updateExecution(localId: Int, price: String? = null, quantity: String? = null, fee: String? = null) {
        _uiState.update { state ->
            state.copy(
                executions = state.executions.map { draft ->
                    if (draft.localId == localId) {
                        draft.copy(
                            price = price ?: draft.price,
                            quantity = quantity ?: draft.quantity,
                            fee = fee ?: draft.fee,
                        )
                    } else {
                        draft
                    }
                },
            )
        }
        recomputePreview()
        recomputePositionSize()
    }

    fun save() {
        val state = _uiState.value
        if (state.symbol.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Symbol is required") }
            return
        }

        val multiplier = state.contractMultiplier.toBigDecimalOrNullSafe() ?: BigDecimal.ONE
        val conversionRate = state.conversionRate.toBigDecimalOrNullSafe() ?: BigDecimal.ONE
        val fees = state.fees.toBigDecimalOrNullSafe() ?: BigDecimal.ZERO

        val execEntities = state.executions.mapNotNull { draft ->
            val p = draft.price.toBigDecimalOrNullSafe() ?: return@mapNotNull null
            val q = draft.quantity.toBigDecimalOrNullSafe() ?: return@mapNotNull null
            val f = draft.fee.toBigDecimalOrNullSafe() ?: BigDecimal.ZERO
            TradeExecutionEntity(
                tradeId = state.tradeId ?: 0L,
                type = draft.type,
                price = p,
                quantity = q,
                fee = f,
                executedAt = Instant.now(),
            )
        }

        val selectedSetup = state.setups.firstOrNull { it.id == state.selectedSetupId }
        val rules = selectedSetup?.rules.orEmpty()
        val checklistTotal = rules.size
        val checklistMet = state.checkedRuleIndexes.count { it in rules.indices }
        // Rule Streaks snapshot: freeze today's rule texts + outcomes with the
        // trade so later setup edits never rewrite history. Every save from
        // trade entry rates the trade (legacy trades stay unrated until edited).
        val failedRulesSnapshot = rules.filterIndexed { index, _ ->
            index !in state.checkedRuleIndexes
        }

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            val accountId = state.accountId ?: repository.getOrCreateDefaultAccount().id
            val now = Instant.now()
            val entity = TradeEntity(
                id = state.tradeId ?: 0L,
                accountId = accountId,
                setupId = state.selectedSetupId,
                symbol = state.symbol.trim().uppercase(),
                assetClass = state.assetClass,
                direction = state.direction,
                status = state.status,
                plannedEntry = state.plannedEntry.toBigDecimalOrNullSafe(),
                initialStop = state.initialStop.toBigDecimalOrNullSafe(),
                target = state.target.toBigDecimalOrNullSafe(),
                contractMultiplier = multiplier,
                conversionRate = conversionRate,
                fees = fees,
                openTime = state.loadedOpenTime ?: now,
                closeTime = if (state.status == TradeStatus.CLOSED) {
                    state.loadedCloseTime ?: now
                } else {
                    null
                },
                timeframe = state.timeframe.trim(),
                notes = state.notes.trim(),
                checklistMet = checklistMet,
                checklistTotal = checklistTotal,
                isRuleRated = true,
                ruleHasSetup = selectedSetup != null,
                ruleSnapshotTotal = checklistTotal,
                ruleSnapshotMet = checklistMet,
                failedRulesSnapshot = failedRulesSnapshot,
            )
            repository.saveTrade(
                trade = entity,
                executions = execEntities,
                tagIds = state.selectedTagIds.toList(),
            )
            _uiState.update { it.copy(isSaving = false, savedSuccessfully = true) }
        }
    }

    private fun recomputePreview() {
        val state = _uiState.value
        val validExecs = state.executions.mapNotNull { draft ->
            val p = draft.price.toBigDecimalOrNullSafe() ?: return@mapNotNull null
            val q = draft.quantity.toBigDecimalOrNullSafe() ?: return@mapNotNull null
            val f = draft.fee.toBigDecimalOrNullSafe() ?: BigDecimal.ZERO
            ExecutionInput(draft.type, p, q, f)
        }
        if (validExecs.isEmpty()) {
            _uiState.update { it.copy(previewMetrics = null) }
            return
        }
        val metrics = TradeCalculator.calculate(
            TradeCalcInput(
                direction = state.direction,
                executions = validExecs,
                initialStop = state.initialStop.toBigDecimalOrNullSafe(),
                contractMultiplier = state.contractMultiplier.toBigDecimalOrNullSafe() ?: BigDecimal.ONE,
                conversionRate = state.conversionRate.toBigDecimalOrNullSafe() ?: BigDecimal.ONE,
                tradeFees = state.fees.toBigDecimalOrNullSafe() ?: BigDecimal.ZERO,
            ),
        )
        _uiState.update { it.copy(previewMetrics = metrics) }
    }

    private fun recomputePositionSize() {
        val state = _uiState.value
        val balance = state.calcBalance.toBigDecimalOrNullSafe() ?: return
        val riskPct = state.calcRiskPercent.toBigDecimalOrNullSafe() ?: return
        val entry = state.plannedEntry.toBigDecimalOrNullSafe()
            ?: state.executions.firstOrNull { it.type == ExecutionType.ENTRY }?.price?.toBigDecimalOrNullSafe()
            ?: return
        val stop = state.initialStop.toBigDecimalOrNullSafe() ?: return
        val multiplier = state.contractMultiplier.toBigDecimalOrNullSafe() ?: BigDecimal.ONE
        val conversionRate = state.conversionRate.toBigDecimalOrNullSafe() ?: BigDecimal.ONE

        val size = TradeCalculator.calculatePositionSize(
            balance = balance,
            riskPercent = riskPct,
            entryPrice = entry,
            stopPrice = stop,
            contractMultiplier = multiplier,
            conversionRate = conversionRate,
        )
        _uiState.update { it.copy(suggestedSize = size) }
    }

    private fun String.toBigDecimalOrNullSafe(): BigDecimal? {
        val cleaned = trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return runCatching { BigDecimal(cleaned) }.getOrNull()
    }
}
