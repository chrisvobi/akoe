package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp

class ListActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .semantics { testTagsAsResourceId = true },
                ) {
                    items(ITEM_COUNT) { i ->
                        Button(onClick = {}, modifier = Modifier.padding(8.dp).testTag("item-$i")) {
                            Text("Item $i")
                        }
                        if (i == 2) {
                            Box(Modifier.size(48.dp).clickable(role = Role.Button) {}.testTag("unlabeled-icon")) {
                                Box(Modifier.size(24.dp).background(Color.Gray))
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val ITEM_COUNT = 40
    }
}
