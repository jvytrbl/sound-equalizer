package com.bearinmind.equalizer314.audio

/**
 * Whether one audio session (one player) is really playing.
 *
 * Apps like TikTok keep several players per app (the visible video plus
 * pre-loaded next ones). Deciding per app gave every one of them an EQ effect,
 * and too many effects on the Bluetooth output stutter on Pixel. The audio
 * dump tells each player's state, so a session counts only if its own player
 * is started. When the dump has no state for this app, fall back to the app.
 *
 * Pure logic (no Android calls), so it is unit-tested.
 */
object SessionPlaying {

    /**
     * @param playingPackages apps whose media session says "playing"
     * @param startedSessions sessions with a started player in the last dump, or null when unknown
     * @param appSessions every tracked session of [pkg]
     */
    fun isPlaying(sid: Int, pkg: String, playingPackages: Set<String>, startedSessions: Set<Int>?, appSessions: Set<Int>): Boolean {
        if (pkg !in playingPackages) return false
        val started = startedSessions ?: return true
        if (sid in started) return true
        // None of this app's sessions shows as started: the dump can't tell, keep the per-app rule.
        return appSessions.none { it in started }
    }

    /** A paused session lets go at once when another session of the same app is playing (TikTok swipes). */
    fun replacedBySibling(sid: Int, appSessions: Set<Int>, playing: (Int) -> Boolean): Boolean =
        !playing(sid) && appSessions.any { it != sid && playing(it) }
}
