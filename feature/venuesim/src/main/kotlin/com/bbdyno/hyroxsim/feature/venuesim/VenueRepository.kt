package com.bbdyno.hyroxsim.feature.venuesim

import android.content.Context
import com.bbdyno.hyroxsim.core.domain.venue.HyroxVenue
import com.bbdyno.hyroxsim.core.domain.venue.VenueCatalogParser
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VenueRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cachedVenues: List<HyroxVenue> by lazy {
        val raw = context.assets.open("venues_global.json").bufferedReader().use { it.readText() }
        VenueCatalogParser.decodeVenues(raw)
    }

    fun allVenues(): List<HyroxVenue> = cachedVenues

    fun officialVenues(): List<HyroxVenue> = cachedVenues.filter { it.isOfficialMap }

    fun findById(id: String?): HyroxVenue =
        cachedVenues.firstOrNull { it.id == id }
            ?: cachedVenues.firstOrNull { it.id == "seoul-kintex" }
            ?: cachedVenues.first()

    fun search(query: String, officialOnly: Boolean): List<HyroxVenue> {
        val base = if (officialOnly) officialVenues() else cachedVenues
        val q = query.trim().lowercase()
        if (q.isEmpty()) return base
        return base.filter { v ->
            v.defaultName.lowercase().contains(q) ||
                v.venueHallName.lowercase().contains(q) ||
                v.code.lowercase().contains(q) ||
                v.countryCode.lowercase().contains(q) ||
                v.cityKeywords.any { it.lowercase().contains(q) }
        }
    }
}
