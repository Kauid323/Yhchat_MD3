package com.yhchat.canary.ui.chat.ChatComponents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MessageBubbleShapeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun scrollingToLastTwoImagesKeepsTheirCentersTappable() {
        val taps = mutableListOf<Int>()
        compose.setContent {
            // Fixed physical height puts only centers 6 and 7 beyond 8192 px on every density.
            val cardHeight = with(LocalDensity.current) { 1560.toDp() }
            Column(Modifier.verticalScroll(rememberScrollState()).clip(MessageBubbleShape(false))) {
                for (index in 1..7) {
                    Box(
                        Modifier.fillMaxWidth().height(cardHeight).clickable { taps.add(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(32.dp).testTag("center-$index"))
                    }
                }
            }
        }
        for (index in 1..7) {
            compose.onNodeWithTag("center-$index", useUnmergedTree = true)
                .performScrollTo().performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals((1..7).toList(), taps) }
    }

    @Test
    fun resizingRestoresTheSenderCornerInBothDirections() {
        for (mine in listOf(false, true)) {
            val shape = MessageBubbleShape(mine)
            for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
                for (height in listOf(8191f, 8192f, 12000f, 200f)) {
                    val outline = shape.createOutline(Size(800f, height), direction, Density(2f)) as Outline.Rounded
                    val smallLeft = mine == (direction == LayoutDirection.Rtl)
                    val rect = outline.roundRect
                    assertEquals(if (height < 8192f && smallLeft) 8f else 32f, rect.topLeftCornerRadius.x, 0f)
                    assertEquals(if (height < 8192f && !smallLeft) 8f else 32f, rect.topRightCornerRadius.x, 0f)
                    assertEquals(32f, rect.bottomLeftCornerRadius.x, 0f)
                    assertEquals(32f, rect.bottomRightCornerRadius.x, 0f)
                }
            }
        }
    }
}
