package com.crushlauncher.content

import android.content.Intent
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow

const val DEFAULT_RATIO = 16f / 9

/** [time] is a ready string for the details line ("32 min left"); [appPackage] picks the row header's icon; [ratio] is the card's width / height as the app declared it. */
@Immutable // the Intent is never changed after it is built; without this it makes every card unskippable
data class ContentItem(val id: String, val title: String, val subtitle: String? = null, val description: String? = null, val imageUrl: String? = null, val progress: Float? = null, val intent: Intent? = null, val appPackage: String? = null, val time: String? = null, val ratio: Float = DEFAULT_RATIO)

data class ContentRow(val id: String, val title: String, val items: List<ContentItem>)

interface ContentSource { fun rows(): Flow<List<ContentRow>> }
