package com.crushlauncher.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.launch

/**
 * Receives the client id and refresh token that scripts/spotify-login.ps1 sends over ADB. The manifest
 * requires the DUMP permission, which only the ADB shell holds, so other apps cannot call this.
 * Result code 1 = stored, 2 = rejected (what `am broadcast` prints for the script to read).
 */
class SpotifyHandoffReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Spotify.HANDOFF_ACTION) return
        val clientId = intent.getStringExtra(Spotify.EXTRA_CLIENT_ID)
        val refresh = intent.getStringExtra(Spotify.EXTRA_REFRESH_TOKEN)
        val pending = goAsync()
        musicScope.launch {
            try {
                val ok = Spotify.saveHandoff(context.applicationContext, clientId, refresh)
                Log.i("Spotify", "handoff ${if (ok) "stored" else "rejected"}") // never log the values
                pending.resultCode = if (ok) 1 else 2
            } catch (e: Exception) {
                pending.resultCode = 3
            } finally {
                pending.finish()
            }
        }
    }
}
