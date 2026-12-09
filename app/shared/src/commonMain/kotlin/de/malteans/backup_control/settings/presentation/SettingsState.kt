package de.malteans.backup_control.settings.presentation

data class SettingsState(
    val isLoading: Boolean = true,
    val serverUrl: String = "",
    val apiToken: String = "",
    val isTokenVisible: Boolean = false,
    val isServerUrlValid: Boolean = true,
    val isApiTokenValid: Boolean = true,
    val isSaving: Boolean = false,
    val isTestRunning: Boolean = false,
    val isTestSuccessful: Boolean? = null,
    val hasUnsavedChanges: Boolean = false,
    val showDiscardChangesDialog: Boolean = false,
) {
    val canSave: Boolean
        get() = hasUnsavedChanges && isServerUrlValid && isApiTokenValid && !isSaving
}
