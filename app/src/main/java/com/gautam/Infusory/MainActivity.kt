package com.gautam.infusory

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gautam.infusory.core.ui.theme.InfusoryScreeningTaskTheme
import com.gautam.infusory.features.models.presentation.viewer.ModelViewerScreen

/** The app's only Activity. It hosts the model viewer screen and nothing else. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // The 3D background is always dark, so system bars use light icons on a transparent
        // background whatever the system theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            InfusoryScreeningTaskTheme {
                ModelViewerScreen()
            }
        }
    }
}
