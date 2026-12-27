package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp

class SlowListActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(Modifier.safeDrawingPadding().semantics { testTagsAsResourceId = true }) {
                    // Why: at this height the bottom row's button is cut off, which makes TalkBack skip rows.
                    Text("Slow list", Modifier.height(64.dp))
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(ROW_COUNT) { row(it) }
                    }
                    Button(onClick = {}) { Text("Create") }
                }
            }
        }
    }

    @Composable
    private fun row(i: Int) {
        // Why: stands in for a row that is slow to compose, which makes TalkBack skip rows while the scroll animates.
        SystemClock.sleep(ROW_COST_MS)
        Row(
            Modifier.fillMaxWidth().height(80.dp).clickable {}.testTag("row-$i"),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Text("Row $i")
            TextButton(onClick = {}, Modifier.testTag("delete-$i")) { Text("Delete") }
        }
    }

    private companion object {
        const val ROW_COUNT = 25
        const val ROW_COST_MS = 50L
    }
}
