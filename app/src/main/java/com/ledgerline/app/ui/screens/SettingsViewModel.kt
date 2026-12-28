package com.ledgerline.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.biometric.BiometricManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ledgerline.app.data.repository.BackupManager
import com.ledgerline.app.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class SettingsUiState(
    val isLoading: Boolean = true,
    val lockEnabled: Boolean = false,
    val biometricAvailable: Boolean = false,
    val dynamicColorEnabled: Boolean = false,
    /** Effective value: explicit toggle, or follows app lock when unset. */
    val widgetHideAmounts: Boolean = false,
    val lossLimitText: String = "",
    val lossLimitError: String? = null,
    val isBusy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val settingsRepository: SettingsRepository,
    private val backupManager: BackupManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        val biometricAvailable = BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS

        viewModelScope.launch {
            settingsRepository.appLockEnabled.collect { enabled ->
                _uiState.update { it.copy(isLoading = false, biometricAvailable = biometricAvailable, lockEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.dynamicColorEnabled.collect { enabled ->
                _uiState.update { it.copy(dynamicColorEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.widgetHideAmounts.collect { hideAmounts ->
                _uiState.update { it.copy(widgetHideAmounts = hideAmounts) }
            }
        }
        viewModelScope.launch {
            var initializedLossLimit = false
            settingsRepository.dailyLossLimitPercent.collect { percent ->
                if (!initializedLossLimit) {
                    initializedLossLimit = true
                    _uiState.update { it.copy(lossLimitText = percent.toPlainString()) }
                }
            }
        }
    }

    fun setWidgetHideAmounts(hideAmounts: Boolean) {
        viewModelScope.launch {
            settingsRepository.setWidgetHideAmounts(hideAmounts)
        }
    }

    fun setLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAppLockEnabled(enabled)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun updateLossLimitText(value: String) {
        _uiState.update { it.copy(lossLimitText = value, lossLimitError = null) }
    }

    fun saveLossLimit() {
        val parsed = _uiState.value.lossLimitText.trim().replace(",", "")
        val value = runCatching { BigDecimal(parsed) }.getOrNull()
        if (value == null || value < BigDecimal.ZERO) {
            _uiState.update { it.copy(lossLimitError = "Enter a number of 0 or more (e.g. 2 for 2%).") }
            return
        }
        viewModelScope.launch {
            settingsRepository.setDailyLossLimitPercent(value)
            _uiState.update {
                it.copy(lossLimitError = null, message = "Daily loss limit saved: ${value.toPlainString()}% of starting balance.")
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun exportBackup(outputUri: Uri) {
        runBusy {
            val result = backupManager.exportBackup(outputUri)
            _uiState.update { it.copy(message = result.message) }
        }
    }

    fun importBackup(inputUri: Uri) {
        runBusy {
            val result = backupManager.importBackup(inputUri)
            _uiState.update { it.copy(message = result.message) }
            if (result.success) {
                // Swap is complete; restart so Room reopens on restored data.
                backupManager.restartApp()
            }
        }
    }

    fun exportTradesCsv(outputUri: Uri) {
        runBusy {
            val result = backupManager.exportTradesCsv(outputUri)
            _uiState.update { it.copy(message = result.message) }
        }
    }

    fun exportMissedTradesCsv(outputUri: Uri) {
        runBusy {
            val result = backupManager.exportMissedTradesCsv(outputUri)
            _uiState.update { it.copy(message = result.message) }
        }
    }

    fun importTradesCsv(inputUri: Uri) {
        runBusy {
            val result = backupManager.importTradesCsv(inputUri)
            _uiState.update { it.copy(message = result.message) }
        }
    }

    private fun runBusy(block: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            runCatching { block() }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(message = "Something went wrong: ${error.message ?: "unknown error"}")
                    }
                }
            _uiState.update { it.copy(isBusy = false) }
        }
    }
}
