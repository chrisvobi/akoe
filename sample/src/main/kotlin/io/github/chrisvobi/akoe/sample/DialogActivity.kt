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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

class DialogActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var dialogOpen by remember { mutableStateOf(false) }
                Column(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .semantics { testTagsAsResourceId = true },
                ) {
                    Button(onClick = {}, modifier = Modifier.testTag("back")) { Text("Back") }
                    Text("Products", Modifier.semantics { heading() })
                    Button(onClick = { dialogOpen = true }, modifier = Modifier.testTag("delete")) { Text("Delete") }
                }
                if (dialogOpen) {
                    AlertDialog(
                        onDismissRequest = { dialogOpen = false },
                        title = { Text("Are you sure?") },
                        confirmButton = {
                            TextButton(onClick = { dialogOpen = false }, modifier = Modifier.testTag("confirm")) {
                                Text("Confirm")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { dialogOpen = false }, modifier = Modifier.testTag("cancel")) {
                                Text("Cancel")
                            }
                        },
                    )
                }
            }
        }
    }
}
