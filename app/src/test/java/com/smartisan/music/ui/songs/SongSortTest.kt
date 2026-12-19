package com.smartisan.music.ui.songs

import com.smartisan.music.data.settings.LibraryDisplaySettings
import com.smartisan.music.data.settings.toAddedTimeSortOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSortTest {
    private data class SongRow(
        val id: String,
        val addedAt: Long,
        val key: String,
    )

    private val rows =
        listOf(
            SongRow("first", 100L, "first"),
            SongRow("latest", 300L, "latest"),
            SongRow("middle", 200L, "middle"),
        )

    private fun sorted(order: AddedTimeSortOrder): List<String> {
        val comparator =
            addedTimeOrderComparator<SongRow>(
                order,
                { it.addedAt },
                { it.key },
                { it.id },
            )
        return rows.sortedWith(comparator).map { it.id }
    }

    @Test
    fun descendingKeepsExistingNewestFirstOrder() {
        assertEquals(
            listOf("latest", "middle", "first"),
            sorted(AddedTimeSortOrder.Descending),
        )
    }

    @Test
    fun ascendingSortsOldestFirst() {
        assertEquals(
            listOf("first", "middle", "latest"),
            sorted(AddedTimeSortOrder.Ascending),
        )
    }

    @Test
    fun equalAddedTimesUseKeyAndMediaIdTieBreakersInBothDirections() {
        val tied =
            listOf(
                SongRow("id-2", 100L, "same"),
                SongRow("id-1", 100L, "same"),
                SongRow("id-3", 100L, "alpha"),
            )
        listOf(AddedTimeSortOrder.Descending, AddedTimeSortOrder.Ascending).forEach { order ->
            val comparator =
                addedTimeOrderComparator<SongRow>(
                    order,
                    { it.addedAt },
                    { it.key },
                    { it.id },
                )
            assertEquals(
                listOf("id-3", "id-1", "id-2"),
                tied.sortedWith(comparator).map { it.id },
            )
        }
    }

    @Test
    fun toggleSwitchesBetweenDescendingAndAscending() {
        assertEquals(
            AddedTimeSortOrder.Ascending,
            AddedTimeSortOrder.Descending.toggled(),
        )
        assertEquals(
            AddedTimeSortOrder.Descending,
            AddedTimeSortOrder.Ascending.toggled(),
        )
    }

    @Test
    fun missingOrUnknownPreferenceFallsBackToDescending() {
        assertEquals(AddedTimeSortOrder.Descending, (null as String?).toAddedTimeSortOrder())
        assertEquals(AddedTimeSortOrder.Descending, "Unknown".toAddedTimeSortOrder())
        assertEquals(AddedTimeSortOrder.Descending, "Descending".toAddedTimeSortOrder())
        assertEquals(AddedTimeSortOrder.Ascending, "Ascending".toAddedTimeSortOrder())
    }

    @Test
    fun displaySettingsDefaultToDescending() {
        assertEquals(
            AddedTimeSortOrder.Descending,
            LibraryDisplaySettings().addedTimeSortOrder,
        )
    }

    @Test
    fun addedTimeSortLabelUsesTheSameSortTitleForBothDirections() {
        val title = "添加时间"
        assertEquals(
            "添加时间：倒序（最新在前）",
            addedTimeSortOrderLabel(AddedTimeSortOrder.Descending, title),
        )
        assertEquals(
            "添加时间：正序（最早在前）",
            addedTimeSortOrderLabel(AddedTimeSortOrder.Ascending, title),
        )
    }
}
