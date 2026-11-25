package com.crushlauncher.content

import android.content.Intent
import kotlinx.coroutines.flow.Flow

/** [time] is a ready string for the details line ("32 min left"); [appPackage] picks the row header's icon. */
data class ContentItem(val id: String, val title: String, val subtitle: String? = null, val description: String? = null, val imageUrl: String? = null, val progress: Float? = null, val intent: Intent? = null, val appPackage: String? = null, val time: String? = null)

data class ContentRow(val id: String, val title: String, val items: List<ContentItem>)

interface ContentSource { fun rows(): Flow<List<ContentRow>> }
