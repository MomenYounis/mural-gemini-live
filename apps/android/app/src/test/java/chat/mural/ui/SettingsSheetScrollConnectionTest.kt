package chat.mural.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSheetScrollConnectionTest {
    private val connection = preventSheetDismissOnScrollConnection()

    @Test
    fun consumesDownwardPostScrollRegardlessOfSource() {
        val fromDrag = connection.onPostScroll(
            consumed = Offset(0f, 120f),
            available = Offset(15f, 42f),
            source = NestedScrollSource.UserInput,
        )
        val fromFling = connection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(-10f, 88f),
            source = NestedScrollSource.SideEffect,
        )

        assertEquals(Offset(0f, 42f), fromDrag)
        assertEquals(Offset(0f, 88f), fromFling)
    }

    @Test
    fun preservesUpwardAndZeroPostScroll() {
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(Offset.Zero, Offset(12f, -35f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(Offset.Zero, Offset(12f, 0f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(Offset.Zero, Offset(0f, Float.NaN), NestedScrollSource.UserInput),
        )
    }

    @Test
    fun consumesDownwardPostFlingAndPreservesUpwardOrZero() = runTest {
        assertEquals(
            Velocity(0f, 1800f),
            connection.onPostFling(Velocity(0f, 500f), Velocity(40f, 1800f)),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPostFling(Velocity.Zero, Velocity(40f, -1800f)),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPostFling(Velocity.Zero, Velocity(40f, 0f)),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPostFling(Velocity.Zero, Velocity(0f, Float.NaN)),
        )
    }

    @Test
    fun doesNotInterceptPreScrollOrPreFling() = runTest {
        assertEquals(
            Offset.Zero,
            connection.onPreScroll(Offset(5f, 100f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Offset.Zero,
            connection.onPreScroll(Offset(5f, -100f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPreFling(Velocity(0f, 1000f)),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPreFling(Velocity(0f, -1000f)),
        )
    }

    @Test
    fun scrollForwardingDraggableStateNegatesVerticalDeltasAndPreservesPriority() = runTest {
        val recordedPriorities = mutableListOf<MutatePriority>()
        val recordedScrollDeltas = mutableListOf<Float>()
        val recordedRawDeltas = mutableListOf<Float>()
        val fakeScrollState = object : ScrollableState {
            override val isScrollInProgress: Boolean = false
            override fun dispatchRawDelta(delta: Float): Float {
                recordedRawDeltas += delta
                return delta
            }

            override suspend fun scroll(
                scrollPriority: MutatePriority,
                block: suspend ScrollScope.() -> Unit,
            ) {
                recordedPriorities += scrollPriority
                val scope = object : ScrollScope {
                    override fun scrollBy(pixels: Float): Float {
                        recordedScrollDeltas += pixels
                        return pixels
                    }
                }
                scope.block()
            }
        }

        val draggableState = scrollForwardingDraggableState(fakeScrollState)
        draggableState.drag(MutatePriority.UserInput) {
            dragBy(120f)
            dragBy(-45f)
            dragBy(0f)
            dragBy(Float.NaN)
            dragBy(Float.POSITIVE_INFINITY)
            dragBy(Float.NEGATIVE_INFINITY)
        }
        draggableState.dispatchRawDelta(80f)
        draggableState.dispatchRawDelta(-25f)
        draggableState.dispatchRawDelta(0f)
        draggableState.dispatchRawDelta(Float.NaN)
        draggableState.dispatchRawDelta(Float.POSITIVE_INFINITY)

        assertEquals(listOf(MutatePriority.UserInput), recordedPriorities)
        assertEquals(listOf(-120f, 45f), recordedScrollDeltas)
        assertEquals(listOf(-80f, 25f), recordedRawDeltas)
    }
}
