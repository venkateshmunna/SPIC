package com.synapse.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.synapse.app.data.repository.DebateRepository
import com.synapse.app.data.repository.AppSettingsStore
import com.synapse.app.data.repository.AccountRepository
import com.synapse.app.data.repository.WorkspaceRepository

class SynapseViewModelFactory(
    private val debateRepository: DebateRepository,
    private val accountRepository: AccountRepository,
    private val settingsStore: AppSettingsStore,
    private val workspaceRepository: WorkspaceRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SynapseViewModel::class.java)) {
            "Unsupported ViewModel type: ${modelClass.name}"
        }
        @Suppress("UNCHECKED_CAST")
        return SynapseViewModel(
            debateRepository,
            accountRepository,
            settingsStore,
            workspaceRepository
        ) as T
    }
}
