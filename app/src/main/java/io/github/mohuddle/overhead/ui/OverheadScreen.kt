package io.github.mohuddle.overhead.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.mohuddle.overhead.domain.Aircraft
import io.github.mohuddle.overhead.domain.Place
import io.github.mohuddle.overhead.ui.theme.OverheadTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverheadScreen(
    state: ScreenState,
    draft: String,
    onDraft: (String) -> Unit,
    onSet: () -> Unit,
    onDevice: () -> Unit,
    onWatch: () -> Unit,
    onNotify: () -> Unit,
    onClear: () -> Unit,
    onRing: (Int) -> Unit,
    onRow: (String) -> Unit,
    onRefresh: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Overhead") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    Surface(
                        color = if (state.watching) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .padding(end = 16.dp)
                            .semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = "Watch status: ${state.badge}"
                            },
                    ) {
                        Text(
                            text = state.badge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
            )
        },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { if (state.canRefresh) onRefresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .imePadding(),
                    contentPadding = PaddingValues(
                        start = padding.calculateStartPadding(layoutDirection) + 20.dp,
                        top = padding.calculateTopPadding() + 12.dp,
                        end = padding.calculateEndPadding(layoutDirection) + 20.dp,
                        bottom = padding.calculateBottomPadding() + 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = state.statusLine,
                                color = if (state.statusAccent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                },
                            )
                            OutlinedTextField(
                                value = draft,
                                onValueChange = onDraft,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Location") },
                                placeholder = { Text(state.placeholder) },
                                isError = state.placeError != null,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (!state.isGeocoding) {
                                            keyboardController?.hide()
                                            onSet()
                                        }
                                    },
                                ),
                                trailingIcon = if (draft.isNotEmpty()) {
                                    {
                                        TextButton(
                                            onClick = { onDraft("") },
                                            modifier = Modifier.semantics {
                                                contentDescription = "Clear location input"
                                            },
                                        ) {
                                            Text("×")
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        keyboardController?.hide()
                                        onSet()
                                    },
                                    enabled = !state.isGeocoding,
                                ) {
                                    if (state.isGeocoding) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Setting...")
                                    } else {
                                        Text("Set")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onDevice,
                                    enabled = !state.isLocating,
                                ) {
                                    if (state.isLocating) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Locating...")
                                    } else {
                                        Text("Device")
                                    }
                                }
                            }
                            state.placeError?.let { errorText ->
                                Text(
                                    errorText,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    },
                                )
                            }
                            state.deviceError?.let { errorText ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        errorText,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        },
                                    )
                                    if (state.deviceSettingsVisible) {
                                        TextButton(
                                            onClick = onOpenSettings,
                                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                                        ) {
                                            Text("Open settings")
                                        }
                                    }
                                }
                            }
                            state.placeLine?.let {
                                Text(
                                    it,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                state.rings.forEach { chip ->
                                    FilterChip(
                                        selected = chip.selected,
                                        onClick = { onRing(chip.ring) },
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                "${chip.ring} mile alert ring, ${chip.count} aircraft inside"
                                        },
                                        label = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(chip.label)
                                                Text(
                                                    " ${chip.count}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                )
                                            }
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
                                        ),
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(onClick = onWatch, enabled = state.watchEnabled) {
                                    Text(state.watchLabel)
                                }
                                if (state.notifyOn) {
                                    Button(
                                        onClick = onNotify,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary,
                                        ),
                                    ) { Text(state.notifyLabel) }
                                } else {
                                    OutlinedButton(onClick = onNotify) { Text(state.notifyLabel) }
                                }
                                if (state.clearVisible) {
                                    TextButton(onClick = onClear) { Text("Clear") }
                                }
                            }
                            state.notifyError?.let { errorText ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        errorText,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        },
                                    )
                                    if (state.notifySettingsVisible) {
                                        TextButton(
                                            onClick = onOpenSettings,
                                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                                        ) {
                                            Text("Open settings")
                                        }
                                    }
                                }
                            }
                            state.emptyCopy?.let {
                                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    itemsIndexed(
                        items = state.rows,
                        key = { _, row -> row.url },
                        contentType = { _, _ -> "plane" },
                    ) { index, row ->
                        AircraftRowItem(
                            row = row,
                            showDivider = index < state.rows.lastIndex,
                            onClick = { onRow(row.url) },
                        )
                    }
                    state.caption?.let { caption ->
                        item(key = "caption") {
                            Text(
                                caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AircraftRowItem(
    row: PlaneRow,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (row.insideOneMile) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.background
    }
    val accentColor = if (row.insideOneMile) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onBackground
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            color = containerColor,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .clickable(onClickLabel = "Open on ADS-B Exchange", onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = row.contentDescription
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = if (row.insideOneMile) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = MaterialTheme.shapes.extraSmall,
                ) {
                    Text(
                        text = "${row.distanceLabel} ${row.compass}",
                        color = if (row.insideOneMile) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        modifier = Modifier
                            .widthIn(min = 84.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.callsign,
                        color = accentColor,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (row.subtitle.isNotBlank()) {
                        Text(
                            text = row.subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (row.altitudeLabel.isNotBlank()) {
                        Text(
                            text = row.altitudeLabel,
                            color = accentColor,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = "↗",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.surfaceVariant,
                thickness = 1.dp,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OverheadScreenLightPreview() {
    OverheadTheme(darkTheme = false) {
        OverheadScreen(
            state = previewState(),
            draft = "Santa Monica",
            onDraft = {},
            onSet = {},
            onDevice = {},
            onWatch = {},
            onNotify = {},
            onClear = {},
            onRing = {},
            onRow = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OverheadScreenDarkPreview() {
    OverheadTheme(darkTheme = true) {
        OverheadScreen(
            state = previewState(),
            draft = "",
            onDraft = {},
            onSet = {},
            onDevice = {},
            onWatch = {},
            onNotify = {},
            onClear = {},
            onRing = {},
            onRow = {},
        )
    }
}

private fun previewState(): ScreenState = present(
    PresentInput(
        place = Place(34.0195, -118.4912, "manual", "Santa Monica", null),
        rings = listOf(1, 5, 10),
        notify = true,
        watch = true,
        aircraft = listOf(
            Aircraft(
                hex = "a5d28c",
                callsign = "UAL2373",
                registration = "N47412",
                type = "B39M",
                desc = "BOEING 737 MAX 9",
                lat = 34.02,
                lon = -118.49,
                altFt = 4200,
                ground = false,
                gsKt = 288.0,
                track = 268.0,
                miles = 0.8,
                bearing = 45.0,
                ring = 1,
                seen = 1.2,
            ),
            Aircraft(
                hex = "acdfe5",
                callsign = "N172SP",
                registration = "N172SP",
                type = "C172",
                desc = "",
                lat = 34.05,
                lon = -118.45,
                altFt = 2500,
                ground = false,
                gsKt = 110.0,
                track = 90.0,
                miles = 3.4,
                bearing = 135.0,
                ring = 5,
                seen = 4.0,
            ),
        ),
        error = "",
        counts = mapOf("1" to 1, "5" to 2, "10" to 2),
        lastSuccessProvider = "adsb.fi",
        timeLabel = "3:04 PM",
        placeError = null,
        deviceError = null,
        notifyDenied = false,
        hasPolled = true,
    ),
)
