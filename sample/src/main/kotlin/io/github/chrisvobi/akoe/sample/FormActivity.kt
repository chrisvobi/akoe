package io.github.chrisvobi.akoe.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

class FormActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var name by remember { mutableStateOf("") }
                Column(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .semantics { testTagsAsResourceId = true },
                ) {
                    Text("Sign up", Modifier.semantics { heading() })
                    TextField(name, { name = it }, Modifier.testTag("name"), label = { Text("Name") })
                    Button(onClick = {}, modifier = Modifier.testTag("submit")) { Text("Submit") }
                }
            }
        }
    }
}
