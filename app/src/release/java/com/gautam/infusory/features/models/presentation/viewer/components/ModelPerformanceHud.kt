package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gautam.infusory.core.render.SceneRenderer

/** Release build: no performance HUD (the real one is in the debug source set). */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun ModelPerformanceHud(sceneRenderer: SceneRenderer, modifier: Modifier = Modifier) = Unit
