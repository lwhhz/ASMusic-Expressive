package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.Fixtures
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.TodayCardsPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayCardsPolicyTest {
    @Test
    fun newReleaseIsAvailableInPickerAndPreservedInSelection() {
        assertTrue(PlaylistKind.NewRelease in Fixtures.allTodayKinds)
        val normalized =
            TodayCardsPolicy.normalize(
                listOf(PlaylistKind.Daily, PlaylistKind.NewRelease),
            )
        assertEquals(listOf(PlaylistKind.Daily, PlaylistKind.NewRelease), normalized)
    }

    @Test
    fun newReleaseCanBeTheOnlySelectedCard() {
        assertEquals(
            listOf(PlaylistKind.NewRelease),
            TodayCardsPolicy.normalize(listOf(PlaylistKind.NewRelease)),
        )
    }

    @Test
    fun emptySelectionFallsBackToDefaultsAndDuplicatesAreRemoved() {
        assertEquals(Fixtures.defaultTodayKinds, TodayCardsPolicy.normalize(emptyList()))
        assertEquals(
            listOf(PlaylistKind.Liked, PlaylistKind.Custom),
            TodayCardsPolicy.normalize(
                listOf(PlaylistKind.Liked, PlaylistKind.Custom, PlaylistKind.Liked),
            ),
        )
    }

    @Test
    fun pickerExposesEveryPlaylistKindExactlyOnce() {
        assertEquals(
            PlaylistKind.entries.toList(),
            Fixtures.allTodayKinds,
        )
        assertEquals(Fixtures.allTodayKinds.size, Fixtures.allTodayKinds.distinct().size)
    }
}
