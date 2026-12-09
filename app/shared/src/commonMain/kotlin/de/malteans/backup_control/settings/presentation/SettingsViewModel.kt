package de.malteans.backup_control.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.malteans.backup_control.Endpoints
import de.malteans.backup_control.core.data.network.HttpStatusException
import de.malteans.backup_control.core.data.settings.ServerConfigRepository
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class SettingsViewModel(
    private val serverConfigRepository: ServerConfigRepository,
    private val client: HttpClient,
): ViewModel() {
    companion object {
        private val SERVER_URL_REGEX = Regex("^https://([\\w.-]+)(:\\d+)?(/.*)?$")
        private val HOST_DOMAIN_PATTERN = Regex("[a-zA-Z]+\\.[a-zA-Z]+")
        private const val MIN_API_TOKEN_LENGTH = 32
    }

    private var savedServerUrl: String = ""
    private var savedApiToken: String = ""

    private val _state = MutableStateFlow(SettingsState())
    val state = _state
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SettingsState()
        )

    init {
        viewModelScope.launch {
            val serverConfig = serverConfigRepository.getServerConfig()
            savedServerUrl = serverConfig?.serverUrl ?: ""
            savedApiToken = serverConfig?.apiToken ?: ""
            _state.update { it.copy(
                isLoading = false,
                serverUrl = savedServerUrl,
                apiToken = savedApiToken,
                isServerUrlValid = isValidServerUrl(savedServerUrl),
                isApiTokenValid = isApiTokenValid(savedApiToken),
            ) }
        }
    }

    fun onAction(action: SettingsAction) {
        when (action) {
            is SettingsAction.OnBack -> _state.update { it.copy(showDiscardChangesDialog = true) }
            is SettingsAction.DismissDiscardDialog -> _state.update { it.copy(showDiscardChangesDialog = false) }
            is SettingsAction.DiscardChanges -> throw IllegalArgumentException("$action should be handled in RootScreen")
            is SettingsAction.ChangeServerUrl -> _state.update { it.copy(
                serverUrl = action.url,
                isServerUrlValid = isValidServerUrl(action.url),
                isTestSuccessful = null,
                hasUnsavedChanges = hasUnsavedChanges(action.url, it.apiToken),
            ) }
            is SettingsAction.ChangeApiToken -> _state.update { it.copy(
                apiToken = action.token,
                isApiTokenValid = isApiTokenValid(action.token),
                isTestSuccessful = null,
                hasUnsavedChanges = hasUnsavedChanges(it.serverUrl, action.token),
            ) }
            SettingsAction.ToggleTokenVisibility -> _state.update { it.copy(isTokenVisible = !it.isTokenVisible) }
            SettingsAction.Save -> save()
            SettingsAction.SaveAndClose -> save()
            SettingsAction.TestConnection -> testConnection()
        }
    }

    private fun save() {
        val currentState = _state.value
        if (!isValidServerUrl(currentState.serverUrl)) {
            _state.update { it.copy(isServerUrlValid = false) }
            return
        }

        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val urlResult = serverConfigRepository.setServerUrl(currentState.serverUrl)
            val tokenResult = serverConfigRepository.setApiToken(currentState.apiToken)
            urlResult.fold(
                onSuccess = {
                    tokenResult
                        .onSuccess {
                            savedServerUrl = currentState.serverUrl.trim()
                            savedApiToken = currentState.apiToken.trim()
                            _state.update { it.copy(
                                isSaving = false,
                                hasUnsavedChanges = false,
                                showDiscardChangesDialog = false,
                            ) }
                        }
                        .onFailure {
                            _state.update { it.copy(isSaving = false) }
                        }
                },
                onFailure = {
                    _state.update { it.copy(isSaving = false) }
                },
            )
        }
    }

    private fun testConnection() {
        val currentState = _state.value
        if (!isValidServerUrl(currentState.serverUrl)) {
            _state.update { it.copy(isServerUrlValid = false) }
            return
        }

        _state.update { it.copy(isTestRunning = true, isTestSuccessful = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val response = client.get(Endpoints.Backup.GetAll.url(currentState.serverUrl)) {
                    header("Authorization", "Bearer ${currentState.apiToken}")
                }
                if (response.status.isSuccess()) {
                    Result.success(Unit)
                } else {
                    Result.failure(HttpStatusException(
                        statusCode = response.status,
                        data = response.bodyAsText().ifBlank { null },
                    ))
                }
            }.onFailure {
                if (it is CancellationException) {
                    ensureActive()
                }
            }.getOrDefault(Result.failure(Exception("Could not execute request")))

            _state.update { it.copy(
                isTestRunning = false,
                isTestSuccessful = result.isSuccess,
            ) }
        }
    }

    private fun hasUnsavedChanges(serverUrl: String, apiToken: String): Boolean =
        serverUrl.trim() != savedServerUrl || apiToken.trim() != savedApiToken

    private fun isValidServerUrl(url: String): Boolean {
        val host = SERVER_URL_REGEX.matchEntire(url.trim())?.groupValues?.get(1) ?: return false
        return host.contains(HOST_DOMAIN_PATTERN)
    }

    private fun isApiTokenValid(token: String): Boolean = token.trim().length >= MIN_API_TOKEN_LENGTH
}
