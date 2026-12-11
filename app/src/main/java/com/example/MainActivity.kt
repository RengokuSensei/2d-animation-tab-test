package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.frameforge.log.AppLogger
import com.example.frameforge.ui.home.HomeNavHost
import com.example.frameforge.ui.settings.StudioAppearance
import com.example.frameforge.ui.settings.StudioScaledRoot
import com.example.frameforge.viewmodel.StudioViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private val studioViewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        AppLogger.i("LIFECYCLE", "MainActivity onCreate invoked")
        StudioAppearance.load(this)
        enableEdgeToEdge()
        StudioAppearance.applyWindowFlags(this)
        setContent {
            MyApplicationTheme {
                StudioScaledRoot {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        HomeNavHost(viewModel = studioViewModel)
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            StudioAppearance.applyWindowFlags(this)
        }
    }

    override fun onResume() {
        super.onResume()
        StudioAppearance.applyWindowFlags(this)
        AppLogger.i("LIFECYCLE", "MainActivity onResume")
    }

    override fun onPause() {
        super.onPause()
        AppLogger.i("LIFECYCLE", "MainActivity onPause")
    }
}
