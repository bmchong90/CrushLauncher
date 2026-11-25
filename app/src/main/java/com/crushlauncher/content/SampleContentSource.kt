package com.crushlauncher.content

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Debug-only fake rows; art is a solid colour derived from the item id (no imageUrl, no network). */
class SampleContentSource : ContentSource {
    override fun rows(): Flow<List<ContentRow>> = flowOf(
        listOf("Continue watching", "Recommended", "Trending").mapIndexed { r, title ->
            ContentRow(
                id = "sample-$r",
                title = title,
                items = (1..10).map { i ->
                    ContentItem(
                        id = "sample-$r-$i",
                        title = "$title item $i",
                        subtitle = "Sample - 2024",
                        description = "Placeholder description for sample item $i in the $title row.",
                        progress = if (r == 0) i / 10f else null,
                    )
                },
            )
        },
    )
}
