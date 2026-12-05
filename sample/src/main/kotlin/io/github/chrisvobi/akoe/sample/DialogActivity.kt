package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

open class DialogActivity(private val restoreFocus: Boolean = false) : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var dialogOpen by remember { mutableStateOf(false) }
                var closes by remember { mutableIntStateOf(0) }
                val deleteFocus = remember { FocusRequester() }
                LaunchedEffect(closes) { if (restoreFocus && closes > 0) deleteFocus.requestFocus() }
                val close: () -> Unit = {
                    dialogOpen = false
                    closes++
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .semantics { testTagsAsResourceId = true },
                ) {
                    Button(onClick = {}, modifier = Modifier.testTag("back")) { Text("Back") }
                    Text("Products", Modifier.semantics { heading() })
                    Button(
                        onClick = { dialogOpen = true },
                        modifier = Modifier.testTag("delete").focusRequester(deleteFocus),
                    ) { Text("Delete") }
                }
                if (dialogOpen) {
                    AlertDialog(
                        onDismissRequest = close,
                        title = { Text("Are you sure?") },
                        confirmButton = {
                            TextButton(onClick = close, modifier = Modifier.testTag("confirm")) {
                                Text("Confirm")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = close, modifier = Modifier.testTag("cancel")) {
                                Text("Cancel")
                            }
                        },
                    )
                }
            }
        }
    }
}

class FocusRestoringDialogActivity : DialogActivity(restoreFocus = true)
