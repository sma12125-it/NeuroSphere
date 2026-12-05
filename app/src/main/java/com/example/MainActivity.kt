package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ai.security.configureAppCheck
import com.example.ui.MainScreen
import com.example.ui.NeuroSphereViewModel
import com.example.ui.theme.NeuroSphereTheme

class MainActivity : ComponentActivity() {

    private val viewModel: NeuroSphereViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModel/Firebase access
        val appCheckReady = configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val vm = viewModel
        vm.onAppCheckInitialized(appCheckReady)

        // STEP 2: Initialize UI
        setContent {
            NeuroSphereTheme {
                MainScreen(viewModel = vm)
            }
        }
    }
}
