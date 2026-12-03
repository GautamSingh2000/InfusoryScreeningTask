package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gautam.infusory.R
import com.gautam.infusory.features.models.domain.model.ModelEntry
import kotlinx.coroutines.launch

/** The "Add model" list, as a bottom sheet. Tapping a row adds that model. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    catalog: List<ModelEntry>,
    isLoading: Boolean,
    onModelPicked: (ModelEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Text(
            text = stringResource(R.string.model_picker_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        when {
            isLoading -> Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                CircularProgressIndicator()
            }
            catalog.isEmpty() -> Text(
                text = stringResource(R.string.model_picker_empty),
                modifier = Modifier.padding(16.dp),
            )
            else -> LazyColumn(Modifier.navigationBarsPadding()) {
                items(catalog, key = { it.id }) { entry ->
                    ListItem(
                        headlineContent = { Text(entry.displayName) },
                        // Rows take the sheet's colour instead of painting their own.
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            // Let the sheet slide away first, then report the pick.
                            coroutineScope
                                .launch { sheetState.hide() }
                                .invokeOnCompletion { onModelPicked(entry) }
                        },
                    )
                }
            }
        }
    }
}
