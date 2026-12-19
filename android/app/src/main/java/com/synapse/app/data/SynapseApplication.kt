package com.synapse.app.data

import android.app.Application
import com.synapse.app.data.remote.RetrofitProvider
import com.synapse.app.data.repository.DefaultDebateRepository
import com.synapse.app.data.repository.DefaultAccountRepository
import com.synapse.app.data.repository.SharedPreferencesUserSessionStore
import com.synapse.app.data.repository.SharedPreferencesAppSettingsStore
import com.synapse.app.data.repository.AccountRepository
import com.synapse.app.data.repository.DefaultWorkspaceRepository
import com.synapse.app.data.repository.DebateRepository
import com.synapse.app.data.repository.AppSettingsStore
import com.synapse.app.data.repository.UserSessionStore
import com.synapse.app.data.repository.WorkspaceRepository

class SynapseApplication : Application() {
    val container: AppContainer by lazy {
        AppContainer(this)
    }
}

class AppContainer(context: android.content.Context) {
    private val applicationContext = context.applicationContext

    val sessionStore: UserSessionStore by lazy {
        SharedPreferencesUserSessionStore(applicationContext)
    }

    val accountRepository: AccountRepository by lazy {
        DefaultAccountRepository(
            service = RetrofitProvider.authService(),
            sessionStore = sessionStore
        )
    }

    val debateRepository: DebateRepository by lazy {
        DefaultDebateRepository(
            RetrofitProvider.debateService(tokenProvider = { sessionStore.read()?.accessToken })
        )
    }

    val workspaceRepository: WorkspaceRepository by lazy {
        DefaultWorkspaceRepository(
            RetrofitProvider.workspaceService(tokenProvider = { sessionStore.read()?.accessToken })
        )
    }

    val settingsStore: AppSettingsStore by lazy {
        SharedPreferencesAppSettingsStore(applicationContext)
    }
}
