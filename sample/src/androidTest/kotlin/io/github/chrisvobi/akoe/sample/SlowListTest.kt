package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.NoAnimations
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration

@RunWith(AndroidJUnit4::class)
class SlowListTest {

    private val config = ComposeUiTestConfig(effectContext = NoAnimations, testTimeout = Duration.INFINITE)

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<SlowListActivity>(config))

    @Test
    fun talkBackSkipsNoRowWhenItScrollsASlowListWithAnimationsOff() {
        assumeTalkBackWalksLongLists()

        val visited = akoe.session { List(SWIPES_PAST_THE_FIRST_SCROLL) { navigateNext().stop?.node?.viewId } }

        val rows = visited.filterNotNull().filter { it.startsWith("row-") }.distinct().take(11)
        assertEquals("$visited", (0..10).map { "row-$it" }, rows)
    }

    private companion object {
        const val SWIPES_PAST_THE_FIRST_SCROLL = 23
    }
}
