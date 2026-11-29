package com.vidora.app.data

import kotlinx.serialization.Serializable

/** Explicit local favorites, independent of automatic search history. No cookies or results saved. */
@Serializable
data class SavedSearch(
    val id: String,
    val label: String,
    val query: String,
    val source: String = VideoSource.ALL.name,
    val filter: String = SearchFilter.ALL.name,
    val duration: String = DurationFilter.ANY.name,
    val date: String = DateFilter.ANY.name,
    val hideLive: Boolean = false,
) {
    val resolvedSource get() = VideoSource.entries.firstOrNull { it.name == source } ?: VideoSource.ALL
    val resolvedFilter get() = SearchFilter.entries.firstOrNull { it.name == filter } ?: SearchFilter.ALL
    val resolvedDuration get() = DurationFilter.entries.firstOrNull { it.name == duration } ?: DurationFilter.ANY
    val resolvedDate get() = DateFilter.entries.firstOrNull { it.name == date } ?: DateFilter.ANY
}

@Serializable
data class VideoSpeed(val url: String, val speed: Float)

object VideoSpeedMemory {
    fun valid(speed: Float) = speed.isFinite() && speed in 0.25f..3f
    fun saved(entries: List<VideoSpeed>, url: String?) = entries.firstOrNull { it.url == url && valid(it.speed) }?.speed
    fun next(entries: List<VideoSpeed>, nextUrl: String, previousUrl: String?, current: Float, default: Float, incognito: Boolean): Float {
        if (incognito) return default
        return saved(entries, nextUrl) ?: if (saved(entries, previousUrl) != null) default else current
    }
}
