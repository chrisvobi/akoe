package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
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

open class CardListActivity : ComponentActivity() {

    protected open val hasFloatingButton = false
    protected open val hasPinnedBar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { cards() } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun cards() {
        val scrolling = if (hasPinnedBar) {
            TopAppBarDefaults.pinnedScrollBehavior()
        } else {
            // Why: the collapsing bar takes the first scroll, so TalkBack gets no scroll event and stays silent longer.
            TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        }
        Scaffold(
            Modifier.nestedScroll(scrolling.nestedScrollConnection).semantics { testTagsAsResourceId = true },
            topBar = { LargeTopAppBar({ Text("Cards") }, scrollBehavior = scrolling) },
            floatingActionButton = { if (hasFloatingButton) addButton() },
        ) { padding ->
            LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(CARD_COUNT) { card(it) }
            }
        }
    }

    @Composable
    private fun addButton() {
        FloatingActionButton(onClick = {}, Modifier.testTag("add")) { Text("Add") }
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

class PinnedBarListActivity : CardListActivity() {
    override val hasPinnedBar = true
}

class FloatingButtonListActivity : CardListActivity() {
    override val hasFloatingButton = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Why: TalkBack loses its place in a list that scrolls without an event: it jumps to the bar or pauses early.
        findViewById<View>(android.R.id.content).accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onRequestSendAccessibilityEvent(host: ViewGroup, child: View, event: AccessibilityEvent) =
                event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED
        }
    }
}
