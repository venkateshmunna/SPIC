package com.synapse.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.synapse.app.data.SynapseApplication
import com.synapse.app.viewmodel.SynapseViewModelFactory
import com.synapse.app.ui.SynapseApp
import com.synapse.app.ui.theme.SynapseTheme
import com.synapse.app.viewmodel.SynapseViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: SynapseViewModel by viewModels {
        val container = (application as SynapseApplication).container
        SynapseViewModelFactory(
            container.debateRepository,
            container.accountRepository,
            container.settingsStore,
            container.workspaceRepository
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            SynapseTheme(theme = state.colorTheme, fontChoice = state.fontChoice) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SynapseApp(viewModel = viewModel)
                }
            }
        }
    }
}
