package com.gautam.infusory

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gautam.infusory.core.ui.theme.InfusoryScreeningTaskTheme
import com.gautam.infusory.features.viewer.presentation.viewer.ViewerScreen

/** The app's only Activity. It hosts the viewer screen and nothing else. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            InfusoryScreeningTaskTheme {
                ViewerScreen()
            }
        }
    }
}
