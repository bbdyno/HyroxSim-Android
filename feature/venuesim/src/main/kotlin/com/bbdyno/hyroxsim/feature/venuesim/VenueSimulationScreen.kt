package com.bbdyno.hyroxsim.feature.venuesim

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.ApexCard
import com.bbdyno.hyroxsim.core.design.CapsulePill
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxSpacing
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.SegmentStrip
import com.bbdyno.hyroxsim.core.design.StripCell
import com.bbdyno.hyroxsim.core.design.UnderlineField
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.venue.HyroxVenue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenueSimulationScreen(
    venueId: String? = null,
    workoutId: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    vm: VenueSimulationViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    var showVenueSheet by remember { mutableStateOf(false) }

    LaunchedEffect(venueId, workoutId) {
        if (venueId != null || workoutId != null) {
            vm.loadContext(venueId, workoutId)
        }
    }

    val venue = ui.selectedVenue
    val timeline = ui.timeline

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HyroxColors.Background)
            .statusBarsPadding()
            .then(if (onBack != null) Modifier.navigationBarsPadding() else Modifier)
            .testTag("venue_sim"),
    ) {
        // Compact 2-Row Map-First Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HyroxSpacing.screen, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onBack != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(HyroxColors.Surface)
                            .border(0.5.dp, HyroxColors.CardRim, RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClick = onBack),
                    ) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null, tint = HyroxColors.TextPrimary)
                    }
                }
                // Venue Selector Card
                ApexCard(
                    cornerRadius = 16.dp,
                    padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    onClick = { showVenueSheet = true },
                    modifier = Modifier.weight(1f).testTag("venue_selector"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (venue != null) "${venue.flagEmoji} ${venue.defaultName}" else "HYROX Arena",
                                style = HyroxType.body(13, FontWeight.Bold),
                                color = HyroxColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (venue != null) {
                                val badge = if (venue.isOfficialMap) {
                                    stringResource(R.string.arena_official_badge)
                                } else {
                                    stringResource(R.string.arena_blueprint_badge)
                                }
                                Text(
                                    text = stringResource(
                                        R.string.arena_meta_format,
                                        badge,
                                        venue.hallWidthMeters,
                                        venue.hallDepthMeters,
                                        venue.trackLengthMeters,
                                    ),
                                    style = HyroxType.body(11),
                                    color = if (venue.isOfficialMap) HyroxColors.Official else HyroxColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (ui.replayWorkout != null) {
                            CapsulePill(
                                text = stringResource(R.string.arena_replay_badge),
                                tint = HyroxColors.Run,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = HyroxColors.TextSecondary,
                        )
                    }
                }

                // 2D / 3D Toggle Capsule
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(HyroxColors.Surface)
                        .border(0.5.dp, HyroxColors.CardRim, RoundedCornerShape(50))
                        .padding(3.dp),
                ) {
                    listOf(false to "2D", true to "3D").forEach { (is3dOption, label) ->
                        val active = ui.is3D == is3dOption
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) HyroxColors.Accent else Color.Transparent)
                                .clickable(role = Role.Tab) { vm.set3D(is3dOption) }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                style = HyroxType.caption(11, 0.8, FontWeight.ExtraBold),
                                color = if (active) Color.Black else HyroxColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            // Row 2: Quick City & Official Filter Capsule Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CapsulePill(
                    text = stringResource(R.string.arena_official_count_chip, ui.officialCount),
                    tint = HyroxColors.Official,
                    filled = ui.officialOnlyFilter,
                    onClick = {
                        vm.toggleOfficialFilter()
                        showVenueSheet = true
                    },
                )
                vm.quickVenueIds.forEach { qId ->
                    val qVenue = ui.venues.firstOrNull { it.id == qId } ?: return@forEach
                    val selected = venue?.id == qVenue.id
                    CapsulePill(
                        text = "${qVenue.flagEmoji} ${qVenue.defaultName.removePrefix("HYROX ")}",
                        tint = if (selected) HyroxColors.Accent else HyroxColors.TextSecondary,
                        filled = selected,
                        onClick = { vm.selectVenue(qVenue.id) },
                    )
                }
            }
        }

        // Center Map Canvas (Map-First hero)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            if (venue != null && timeline != null) {
                VenueCanvas(
                    venue = venue,
                    layout = timeline.layout,
                    athletePos = ui.athletePosition,
                    activeSegment = ui.activeSegment,
                    is3D = ui.is3D,
                    onStationTap = { stationNum -> vm.jumpToStation(stationNum) },
                )
            }
        }

        // Borderless Playback & Strategy Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(HyroxColors.Background)
                .padding(horizontal = HyroxSpacing.screen, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Strategy Banner
            val seg = ui.activeSegment
            if (seg != null && venue != null) {
                val strategyText = when (seg.type) {
                    SegmentType.Run -> stringResource(
                        R.string.arena_strategy_run,
                        seg.ordinal,
                        seg.distanceMeters ?: 1000,
                        seg.inArchSightings ?: 2,
                    )
                    SegmentType.RoxZone -> stringResource(
                        R.string.arena_strategy_rox,
                        venue.roxZoneTransitMeters,
                    )
                    SegmentType.Station -> stringResource(
                        R.string.arena_strategy_station,
                        seg.stationNumber ?: 1,
                        seg.title,
                    )
                }
                val bannerTint = when (seg.type) {
                    SegmentType.Run -> HyroxColors.Run
                    SegmentType.RoxZone -> HyroxColors.RoxZone
                    SegmentType.Station -> HyroxColors.VoltGold
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CapsulePill(text = seg.tag, tint = bannerTint, filled = true)
                    Text(
                        text = strategyText,
                        style = HyroxType.body(12, FontWeight.Bold),
                        color = HyroxColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${HyroxFormat.hms(ui.elapsedSeconds)} / ${HyroxFormat.hms(ui.totalDurationSeconds)}",
                        style = HyroxType.number(12, FontWeight.Bold),
                        color = HyroxColors.TextSecondary,
                    )
                }
            }

            // 31-Segment Capsule Strip
            val segments = timeline?.segments.orEmpty()
            val activeIdx = ui.activeSegment?.index ?: 0
            if (segments.isNotEmpty()) {
                SegmentStrip(
                    cells = segments.map { s ->
                        when {
                            s.index < activeIdx -> StripCell.Ahead
                            s.index == activeIdx -> StripCell.Current
                            else -> StripCell.Upcoming
                        }
                    },
                    cellHeight = 8.dp,
                )
            }

            // Scrub Slider
            Slider(
                value = ui.progressFraction,
                onValueChange = vm::scrubToFraction,
                colors = SliderDefaults.colors(
                    thumbColor = HyroxColors.Accent,
                    activeTrackColor = HyroxColors.Accent,
                    inactiveTrackColor = HyroxColors.Track,
                ),
                modifier = Modifier.height(26.dp),
            )

            // Full-capsule Play/Pause + Speed Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(HyroxColors.Accent)
                        .clickable(role = Role.Button, onClick = vm::togglePlay)
                        .testTag("arena_play_pause"),
                ) {
                    Icon(
                        imageVector = if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                    )
                    Text(
                        text = stringResource(if (ui.isPlaying) R.string.arena_pause else R.string.arena_play).uppercase(),
                        style = HyroxType.wide(13, FontWeight.ExtraBold),
                        color = Color.Black,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(HyroxColors.Surface)
                        .border(0.5.dp, HyroxColors.CardRim, RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = vm::cycleSpeed)
                        .padding(horizontal = 18.dp)
                        .testTag("arena_speed"),
                ) {
                    Text(
                        text = ui.speed.label,
                        style = HyroxType.number(13, FontWeight.ExtraBold),
                        color = HyroxColors.Accent,
                    )
                }
            }

            // Run 1–8 / Station 1–8 Bottom Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (i in 1..8) {
                    val isCurrentRun = ui.activeSegment?.type == SegmentType.Run && ui.activeSegment?.ordinal == i
                    CapsulePill(
                        text = "R$i",
                        tint = if (isCurrentRun) HyroxColors.Run else HyroxColors.TextSecondary,
                        filled = isCurrentRun,
                        onClick = { vm.jumpToRun(i) },
                    )
                    val isCurrentStation = ui.activeSegment?.type == SegmentType.Station && ui.activeSegment?.stationNumber == i
                    CapsulePill(
                        text = "S$i",
                        tint = if (isCurrentStation) HyroxColors.VoltGold else HyroxColors.TextSecondary,
                        filled = isCurrentStation,
                        onClick = { vm.jumpToStation(i) },
                    )
                }
            }
        }
    }

    if (showVenueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVenueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = HyroxColors.Surface,
            contentColor = HyroxColors.TextPrimary,
        ) {
            VenuePickerSheetContent(
                venues = ui.filteredVenues,
                totalCount = ui.venues.size,
                officialCount = ui.officialCount,
                officialOnly = ui.officialOnlyFilter,
                query = ui.searchQuery,
                selectedId = venue?.id,
                onQueryChange = vm::onSearchQueryChanged,
                onToggleOfficialOnly = vm::setOfficialFilter,
                onSelect = { chosen ->
                    vm.selectVenue(chosen.id)
                    showVenueSheet = false
                },
            )
        }
    }
}

@Composable
private fun VenuePickerSheetContent(
    venues: List<HyroxVenue>,
    totalCount: Int,
    officialCount: Int,
    officialOnly: Boolean,
    query: String,
    selectedId: String?,
    onQueryChange: (String) -> Unit,
    onToggleOfficialOnly: (Boolean) -> Unit,
    onSelect: (HyroxVenue) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Caption(stringResource(R.string.arena_sheet_title), color = HyroxColors.Accent, size = 11)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = HyroxColors.TextSecondary)
            UnderlineField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.arena_search_placeholder),
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CapsulePill(
                text = stringResource(R.string.arena_all_venues_chip, totalCount),
                tint = HyroxColors.Accent,
                filled = !officialOnly,
                onClick = { onToggleOfficialOnly(false) },
            )
            CapsulePill(
                text = stringResource(R.string.arena_official_count_chip, officialCount),
                tint = HyroxColors.Official,
                filled = officialOnly,
                onClick = { onToggleOfficialOnly(true) },
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(venues, key = { it.id }) { v ->
                val isSelected = v.id == selectedId
                ApexCard(
                    cornerRadius = 16.dp,
                    backgroundColor = if (isSelected) HyroxColors.SurfaceElevated else HyroxColors.Background,
                    rimColor = if (isSelected) HyroxColors.Accent.copy(alpha = 0.5f) else HyroxColors.CardRim,
                    padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    onClick = { onSelect(v) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(v.flagEmoji, style = HyroxType.body(18))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = v.defaultName,
                                style = HyroxType.body(13, FontWeight.Bold),
                                color = if (isSelected) HyroxColors.Accent else HyroxColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${v.venueHallName} · ${v.hallWidthMeters}×${v.hallDepthMeters}m · ${v.trackLengthMeters}m",
                                style = HyroxType.body(11),
                                color = HyroxColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (v.isOfficialMap) {
                            CapsulePill(
                                text = stringResource(R.string.arena_official_badge),
                                tint = HyroxColors.Official,
                            )
                        }
                    }
                }
            }
        }
    }
}
