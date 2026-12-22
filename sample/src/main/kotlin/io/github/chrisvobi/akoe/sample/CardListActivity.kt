package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp

class CardListActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { cards() } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun cards() {
        // Why: the collapsing bar takes the first scroll, so TalkBack gets no scroll event and stays silent for longer.
        val collapse = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            Modifier.nestedScroll(collapse.nestedScrollConnection).semantics { testTagsAsResourceId = true },
            topBar = { LargeTopAppBar({ Text("Cards") }, scrollBehavior = collapse) },
        ) { padding ->
            LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(CARD_COUNT) { card(it) }
            }
        }
    }

    @Composable
    private fun card(i: Int) {
        Row(
            Modifier.fillMaxWidth().height(80.dp).clickable {}.testTag("card-$i"),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Text("Card $i")
            TextButton(onClick = {}, Modifier.testTag("delete-$i")) { Text("Delete") }
        }
    }

    private companion object {
        const val CARD_COUNT = 25
    }
}
