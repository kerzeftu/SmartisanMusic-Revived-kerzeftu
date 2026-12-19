package com.smartisan.music.data.settings

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.smartisan.music.ui.navigation.DefaultDestinationOrder
import com.smartisan.music.ui.navigation.MaxBottomDestinationCount
import com.smartisan.music.ui.navigation.MinBottomDestinationCount
import com.smartisan.music.ui.navigation.MusicDestination
import com.smartisan.music.ui.navigation.NavigationLayout
import com.smartisan.music.ui.navigation.navigationLayoutFromHiddenTabs
import com.smartisan.music.ui.navigation.normalizedNavigationLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationSettingsTest {

    @Test
    fun defaultLayoutMatchesThreeItemCloudNeutralBottomBar() {
        val layout = NavigationLayout()

        assertEquals(
            listOf(
                MusicDestination.CloudMusic,
                MusicDestination.Songs,
                MusicDestination.More,
            ),
            layout.bottomDestinations,
        )
        assertEquals(3, layout.bottomDestinations.size)
        assertEquals(
            listOf(
                MusicDestination.Playlist,
                MusicDestination.Artist,
                MusicDestination.Album,
                MusicDestination.Genre,
                MusicDestination.LovedSongs,
                MusicDestination.Folder,
            ),
            layout.overflowDestinations,
        )
    }

    @Test
    fun swapAcrossBoundaryKeepsZoneSizes() {
        val swapped =
            NavigationLayout()
                .swap(
                    MusicDestination.CloudMusic,
                    MusicDestination.Artist,
                )

        assertEquals(MusicDestination.Artist, swapped.bottomDestinations.first())
        assertEquals(MusicDestination.Playlist, swapped.overflowDestinations.first())
        assertEquals(MinBottomDestinationCount, swapped.bottomCount)
    }

    @Test
    fun swappingWithinZoneChangesOnlyOrder() {
        val swapped =
            NavigationLayout()
                .swap(
                    MusicDestination.CloudMusic,
                    MusicDestination.Songs,
                )

        assertEquals(
            listOf(
                MusicDestination.Songs,
                MusicDestination.CloudMusic,
                MusicDestination.More,
            ),
            swapped.bottomDestinations,
        )
        assertEquals(NavigationLayout().overflowDestinations, swapped.overflowDestinations)
    }

    @Test
    fun moreIsNeverMovable() {
        val layout = NavigationLayout()

        assertSame(layout, layout.swap(MusicDestination.More, MusicDestination.Genre))
        assertSame(layout, layout.demote(MusicDestination.More))
    }

    @Test
    fun promoteAndDemoteRespectThreeToFiveItemBottomBar() {
        val threeItemBottom = NavigationLayout(bottomCount = MinBottomDestinationCount)
        assertSame(threeItemBottom, threeItemBottom.demote(MusicDestination.Playlist))

        val promoted = threeItemBottom.promote(MusicDestination.Genre)
        assertEquals(MinBottomDestinationCount + 1, promoted.bottomCount)
        assertTrue(promoted.isPinned(MusicDestination.Genre))

        val fullBottom = NavigationLayout(bottomCount = MaxBottomDestinationCount)
        assertSame(fullBottom, fullBottom.promote(MusicDestination.Genre))
    }

    @Test
    fun demotedDestinationBecomesFirstOverflowItem() {
        val promoted = NavigationLayout().promote(MusicDestination.Artist)
        assertTrue(promoted.isPinned(MusicDestination.Artist))

        val demoted = promoted.demote(MusicDestination.Artist)

        assertEquals(MinBottomDestinationCount, demoted.bottomCount)
        assertEquals(MusicDestination.Artist, demoted.overflowDestinations.first())
        assertFalse(demoted.isPinned(MusicDestination.Artist))
    }

    @Test
    fun moveNeverCrossesBottomOverflowBoundary() {
        val layout = NavigationLayout()

        val bottomMove = layout.move(MusicDestination.Songs, 1)
        val overflowMove = layout.move(MusicDestination.Artist, -1)

        assertEquals(layout, bottomMove)
        assertEquals(
            listOf(MusicDestination.Artist, MusicDestination.Playlist, MusicDestination.Album, MusicDestination.Genre, MusicDestination.LovedSongs, MusicDestination.Folder),
            overflowMove.overflowDestinations,
        )
    }

    @Test
    fun accessibilityMoveReordersWithinEachZone() {
        val layout = NavigationLayout()

        val bottomMove = layout.move(MusicDestination.CloudMusic, 1)
        val overflowMove = layout.move(MusicDestination.Folder, -1)

        assertEquals(
            listOf(
                MusicDestination.Songs,
                MusicDestination.CloudMusic,
                MusicDestination.More,
            ),
            bottomMove.bottomDestinations,
        )
        assertEquals(
            listOf(
                MusicDestination.Playlist,
                MusicDestination.Artist,
                MusicDestination.Album,
                MusicDestination.Genre,
                MusicDestination.Folder,
                MusicDestination.LovedSongs,
            ),
            overflowMove.overflowDestinations,
        )
    }

    @Test
    fun normalizationDropsUnknownsAndDuplicatesAndAppendsMissingRoutes() {
        val normalized =
            normalizedNavigationLayout(
                routes = listOf("folder", "unknown", "folder", "songs"),
                bottomCount = 99,
            )

        assertEquals(MusicDestination.Folder, normalized.orderedDestinations[0])
        assertEquals(MusicDestination.Songs, normalized.orderedDestinations[1])
        assertEquals(DefaultDestinationOrder.toSet(), normalized.orderedDestinations.toSet())
        assertEquals(MaxBottomDestinationCount, normalized.bottomCount)
    }

    @Test
    fun hiddenTabsBecomeOverflowInsteadOfUnreachableDestinations() {
        val migrated =
            navigationLayoutFromHiddenTabs(hiddenRoutes = setOf(MusicDestination.Album.route))

        assertFalse(migrated.isPinned(MusicDestination.Album))
        assertTrue(MusicDestination.Album in migrated.overflowDestinations)
        assertEquals(MinBottomDestinationCount, migrated.bottomCount)
        assertEquals(
            listOf(
                MusicDestination.Playlist,
                MusicDestination.Songs,
                MusicDestination.More,
            ),
            migrated.bottomDestinations,
        )
    }

    @Test
    fun migrationRestoresMinimumTwoContentDestinations() {
        val migrated =
            navigationLayoutFromHiddenTabs(
                hiddenRoutes = DefaultDestinationOrder.map(MusicDestination::route).toSet()
            )

        assertEquals(MinBottomDestinationCount, migrated.bottomCount)
        assertEquals(3, migrated.bottomDestinations.size)
    }

    @Test
    fun storedHiddenTabsUseTheCompatibilityMigration() {
        val preferences =
            mutablePreferencesOf(
                stringSetPreferencesKey("hidden_tabs") to setOf(MusicDestination.Album.route)
            )

        val layout = preferences.toNavigationSettings().layout

        assertFalse(layout.isPinned(MusicDestination.Album))
        assertTrue(MusicDestination.Album in layout.overflowDestinations)
    }

    @Test
    fun versionTwoLayoutTakesPrecedenceOverHiddenTabs() {
        val preferences =
            mutablePreferencesOf(
                stringPreferencesKey("ordered_routes_v2") to
                    listOf(
                            MusicDestination.Folder,
                            MusicDestination.Songs,
                            MusicDestination.Playlist,
                            MusicDestination.Artist,
                            MusicDestination.Album,
                            MusicDestination.Genre,
                            MusicDestination.LovedSongs,
                        )
                        .joinToString("|") { it.route },
                intPreferencesKey("bottom_count_v2") to MinBottomDestinationCount,
                stringSetPreferencesKey("hidden_tabs") to setOf(MusicDestination.Folder.route),
            )

        val layout = preferences.toNavigationSettings().layout

        assertTrue(layout.isPinned(MusicDestination.Folder))
        assertEquals(MinBottomDestinationCount, layout.bottomCount)
    }

    @Test
    fun emptyPreferencesUseThreeItemDefault() {
        val layout = mutablePreferencesOf().toNavigationSettings().layout

        assertEquals(
            listOf(
                MusicDestination.CloudMusic,
                MusicDestination.Songs,
                MusicDestination.More,
            ),
            layout.bottomDestinations,
        )
        assertEquals(MinBottomDestinationCount, layout.bottomCount)
    }

    @Test
    fun legacyVersionTwoLayoutKeepsPersistedOrderAndCount() {
        val preferences =
            mutablePreferencesOf(
                stringPreferencesKey("ordered_routes_v2") to
                    listOf(
                            MusicDestination.Playlist,
                            MusicDestination.Artist,
                            MusicDestination.Album,
                            MusicDestination.Songs,
                            MusicDestination.Genre,
                            MusicDestination.LovedSongs,
                            MusicDestination.Folder,
                        )
                        .joinToString("|") { it.route },
                intPreferencesKey("bottom_count_v2") to 4,
            )

        val layout = preferences.toNavigationSettings().layout

        assertEquals(
            listOf(
                MusicDestination.Playlist,
                MusicDestination.Artist,
                MusicDestination.Album,
                MusicDestination.Songs,
                MusicDestination.More,
            ),
            layout.bottomDestinations,
        )
        assertEquals(
            listOf(
                MusicDestination.Genre,
                MusicDestination.LovedSongs,
                MusicDestination.Folder,
                MusicDestination.CloudMusic,
            ),
            layout.overflowDestinations,
        )
    }

    @Test
    fun rememberedPinnedDestinationRestoresAsBottomDestination() {
        val settings =
            NavigationSettings(
                layout = NavigationLayout(),
                lastDestination = MusicDestination.Songs,
                lastPresentedFromMore = true,
            )

        assertEquals(MusicDestination.Songs to false, settings.restoredDestination())
    }

    @Test
    fun rememberedOverflowDestinationRestoresFromMore() {
        val settings =
            NavigationSettings(
                layout = NavigationLayout(),
                lastDestination = MusicDestination.Genre,
            )

        assertEquals(MusicDestination.Genre to true, settings.restoredDestination())
    }

    @Test
    fun missingRememberedDestinationUsesFirstBottomDestination() {
        val settings = NavigationSettings(layout = NavigationLayout())

        assertEquals(MusicDestination.CloudMusic to false, settings.restoredDestination())
    }

    @Test
    fun temporaryPinDoesNotMutatePersistedLayout() {
        val layout = NavigationLayout(bottomCount = MinBottomDestinationCount)
        val effective = layout.bottomDestinationsEnsuring(MusicDestination.Artist)

        assertTrue(MusicDestination.Artist in effective)
        assertEquals(MusicDestination.More, effective.last())
        assertEquals(MinBottomDestinationCount, layout.bottomCount)
        assertFalse(layout.isPinned(MusicDestination.Artist))
    }
}
