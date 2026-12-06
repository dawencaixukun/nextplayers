package dev.anilbeesetti.nextplayer.feature.player.ui.controls

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ControlsBottomViewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun repeatedKeyboardSeeksAccumulateBelowOneSecondWhilePaused() {
        val player = composeRule.runOnIdle { TestPlayer() }
        try {
            showControls(player = player)
            val seekbar = composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            )
            seekbar.requestFocus().assertIsFocused()

            repeat(times = 3) { index ->
                seekbar.performKeyInput { pressKey(Key.DirectionRight) }
                composeRule.runOnIdle {
                    assertEquals(
                        (index + 1) * 600L,
                        player.currentPosition,
                    )
                    assertFalse(player.playWhenReady)
                }
            }
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    @Test
    fun timeLabelChangesOnWholeSecondsAndSwitchesToRemainingTime() {
        val player = composeRule.runOnIdle { TestPlayer() }
        try {
            showControls(player = player)
            composeRule.runOnIdle { player.seekTo(1_999) }
            composeRule.onNodeWithText(text = "00:01 / 01:00").performTouchInput { click() }
            composeRule.onNodeWithText(text = "-00:59 / 01:00").assertExists()

            composeRule.runOnIdle { player.seekTo(2_000) }
            composeRule.onNodeWithText(text = "-00:58 / 01:00").performTouchInput { click() }
            composeRule.onNodeWithText(text = "00:02 / 01:00").assertExists()
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    @Test
    @Config(qualifiers = "w600dp-h800dp-port")
    fun upFromSeekbarEntersTimeThenRightVisitsSpeed() {
        val player = composeRule.runOnIdle { TestPlayer() }
        try {
            showControls(player = player)
            val seekbar = composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            )
            seekbar.requestFocus().performKeyInput { pressKey(Key.DirectionUp) }
            composeRule.onNodeWithText(text = "00:00 / 01:00")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.onNodeWithText(text = "-01:00 / 01:00")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionRight) }
            composeRule.onNodeWithText(text = "1.0")
                .assertIsFocused()
                .performKeyInput { pressKey(Key.DirectionDown) }
            seekbar.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
            composeRule.onNodeWithText(text = "-01:00 / 01:00").assertIsFocused()
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun longVideoMovesSpeedAndRotateBelowSeekbarOnNarrowPlayer() {
        assertControlRows(compact = true)
    }

    @Test
    @Config(qualifiers = "w600dp-h800dp-port")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun widePlayerKeepsSpeedAndRotateAboveSeekbar() {
        assertControlRows(compact = false)
    }

    @Test
    @Config(qualifiers = "w800dp-h800dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun narrowPlayerInWideWindowMovesSpeedAndRotateBelowSeekbar() {
        assertControlRows(
            compact = true,
            modifier = Modifier.width(360.dp),
        )
    }

    private fun assertControlRows(compact: Boolean, modifier: Modifier = Modifier) {
        val player = composeRule.runOnIdle {
            TestPlayer(durationMs = 10_800_000)
        }
        try {
            showControls(
                player = player,
                modifier = modifier,
            )
            composeRule.onNodeWithText(text = "00:00 / 3:00:00").performTouchInput { click() }
            composeRule.onNodeWithText(text = "-3:00:00 / 3:00:00").assertIsDisplayed()
            val seekbarBounds = composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            ).fetchSemanticsNode().boundsInRoot
            if (compact) {
                composeRule.onNodeWithContentDescription(
                    composeRule.activity.getString(R.string.screen_rotation),
                ).performScrollTo()
                val shuffle = composeRule.onNodeWithContentDescription(
                    composeRule.activity.getString(R.string.shuffle_off),
                ).fetchSemanticsNode().boundsInRoot
                val speed = composeRule.onNodeWithContentDescription(
                    composeRule.activity.getString(R.string.select_playback_speed),
                ).fetchSemanticsNode().boundsInRoot
                val rotation = composeRule.onNodeWithContentDescription(
                    composeRule.activity.getString(R.string.screen_rotation),
                ).fetchSemanticsNode().boundsInRoot
                assertTrue(speed.left >= shuffle.right)
                assertTrue(rotation.left >= speed.right)
            }
            listOf(
                R.string.select_playback_speed,
                R.string.screen_rotation,
            ).forEach { resource ->
                val description = composeRule.activity.getString(resource)
                composeRule.onAllNodesWithContentDescription(description).assertCountEquals(1)
                val bounds = composeRule.onNodeWithContentDescription(description)
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue(
                    "Control must be ${if (compact) "below" else "above"} the seekbar",
                    if (compact) {
                        bounds.top >= seekbarBounds.bottom
                    } else {
                        bounds.bottom <=
                            seekbarBounds.top
                    },
                )
            }
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }

    private fun showControls(player: Player, modifier: Modifier = Modifier) {
        composeRule.setContent {
            NextPlayerTheme {
                val progress = rememberProgressStateWithTickInterval(player = player)
                var showRemainingTime by remember { mutableStateOf(value = false) }
                ControlsBottomView(
                    modifier = modifier,
                    player = player,
                    progressState = progress,
                    controlsAlignment = Alignment.Start,
                    videoContentScale = VideoContentScale.BEST_FIT,
                    isPipSupported = true,
                    showRemainingTime = showRemainingTime,
                    onToggleTimeDisplay = { showRemainingTime = !showRemainingTime },
                    onVideoContentScaleClick = {},
                    onVideoContentScaleLongClick = {},
                    onLockControlsClick = {},
                    onPictureInPictureClick = {},
                    onPlaybackSpeedClick = {},
                    onPlayInBackgroundClick = {},
                    onSeek = player::seekTo,
                    onSeekEnd = {},
                )
            }
        }
    }

    private class TestPlayer(durationMs: Long = 60_000) :
        SimpleBasePlayer(Looper.getMainLooper()) {
        private var state = State.Builder()
            .setAvailableCommands(
                Player.Commands.Builder()
                    .addAll(
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_TRACKS,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_SET_SPEED_AND_PITCH,
                    )
                    .build(),
            )
            .setPlaylist(
                listOf(
                    MediaItemData.Builder(
                        "media",
                    ).setDurationUs(durationMs * 1_000).build(),
                ),
            )
            .setContentPositionMs(0)
            .setPlaybackState(Player.STATE_READY)
            .build()

        override fun getState(): State = state

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int,
        ): ListenableFuture<*> {
            state = state.buildUpon()
                .setContentPositionMs(positionMs)
                .setPositionDiscontinuity(
                    Player.DISCONTINUITY_REASON_SEEK,
                    positionMs,
                )
                .build()
            return Futures.immediateVoidFuture()
        }
    }
}
