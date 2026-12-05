package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp

class MatchingActivity : ComponentActivity() {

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
                    Button(onClick = {}, modifier = Modifier.testTag("save")) { Text("Save") }
                    CircularProgressIndicator()
                    Row(Modifier.clickable {}) {
                        Text("Ada Lovelace")
                        Text("Mathematician", Modifier.testTag("card-subtitle"))
                    }
                    Text("Plain text")
                    Box(
                        Modifier.size(48.dp).clickable(role = Role.Button) {}.testTag("unlabeled-icon"),
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(24.dp).background(Color.Gray)) }
                    Button(onClick = {}, modifier = Modifier.testTag("cleared-button").clearAndSetSemantics {}) {
                        Text("Pay")
                    }
                    Row(Modifier.clickable {}.clearAndSetSemantics { contentDescription = "Cleared card" }) {
                        Text("Hidden")
                    }
                    Text("Decoration", Modifier.testTag("hidden-text").semantics { hideFromAccessibility() })
                    Image(ColorPainter(Color.LightGray), null, Modifier.size(32.dp).testTag("decorative-image"))
                    Box(
                        Modifier
                            .size(48.dp)
                            .clickable(role = Role.Button) {}
                            .semantics { contentDescription = "Search" },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(24.dp).background(Color.Gray)) }
                    Button(onClick = {}, enabled = false, modifier = Modifier.testTag("checkout")) {
                        Text("Checkout")
                    }
                    Button(onClick = { dialogOpen = true }, modifier = Modifier.testTag("open-dialog")) {
                        Text("Open dialog")
                    }
                }
                if (dialogOpen) {
                    AlertDialog(
                        onDismissRequest = { dialogOpen = false },
                        confirmButton = {
                            TextButton(onClick = { dialogOpen = false }, modifier = Modifier.testTag("confirm")) {
                                Text("Confirm")
                            }
                        },
                        text = { Text("Delete it?") },
                    )
                }
            }
        }
    }
}
