package io.github.mriganka13.clearweigh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.mriganka13.clearweigh.ui.MainViewModel
import io.github.mriganka13.clearweigh.ui.ClearWeighApp
import io.github.mriganka13.clearweigh.ui.theme.ClearWeighTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as ClearWeighApplication).coordinator)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClearWeighTheme {
                ClearWeighApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as ClearWeighApplication).coordinator.bleManager.refreshAdapterState()
        viewModel.refreshHealthConnect()
    }
}
