package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Height
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.geometry.GeometryEngine
import com.example.model.DefaultHeightsMm
import com.example.model.ProjectSettings
import com.example.model.UnitSystem
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors

@Composable
fun DefaultHeightsSettingsCard(
    settings: ProjectSettings,
    isProjectScope: Boolean,
    onUpdateDefaultHeights: ((DefaultHeightsMm) -> DefaultHeightsMm) -> Unit,
    onApplyToExisting: (() -> Unit)? = null
) {
    val heights = settings.defaultHeights
    val unit = settings.unitSystem
    val decimals = settings.dimensionDecimals
    var appliedFeedback by remember(heights) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("default_heights_settings_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LocalPlanSketchColors.current.segmentedBackground,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Height,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Default heights",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "New items use these defaults unless you tap Apply to existing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Structure & Openings
            DefaultHeightStepperRow(
                label = "Ceiling",
                valueMm = heights.ceilingHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 500.0,
                maxMm = 10_000.0,
                tagPrefix = "default_height_ceiling",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(ceilingHeightMm = v) } }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            DefaultHeightStepperRow(
                label = "Door height",
                valueMm = heights.doorHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 100.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_door",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(doorHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Door elevation",
                valueMm = heights.doorElevationMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = true,
                minMm = 0.0,
                maxMm = (heights.ceilingHeightMm - heights.doorHeightMm).coerceAtLeast(0.0),
                tagPrefix = "default_elevation_door",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(doorElevationMm = v) } }
            )

            DefaultHeightStepperRow(
                label = "Window height",
                valueMm = heights.windowHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 100.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_window",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(windowHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Window elevation",
                valueMm = heights.windowElevationMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = true,
                minMm = 0.0,
                maxMm = (heights.ceilingHeightMm - heights.windowHeightMm).coerceAtLeast(0.0),
                tagPrefix = "default_elevation_window",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(windowElevationMm = v) } }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Furniture & Fixtures
            DefaultHeightStepperRow(
                label = "Double Bed",
                valueMm = heights.bedHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_bed",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(bedHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Sofa",
                valueMm = heights.sofaHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_sofa",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(sofaHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Dining Table",
                valueMm = heights.diningTableHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_dining_table",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(diningTableHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Chair",
                valueMm = heights.chairHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_chair",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(chairHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Wardrobe",
                valueMm = heights.wardrobeHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_wardrobe",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(wardrobeHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Kitchen base cabinet",
                valueMm = heights.kitchenBaseHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_kitchen_base",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(kitchenBaseHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Wall cabinet height",
                valueMm = heights.wallCabinetHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_wall_cabinet",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(wallCabinetHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Wall cabinet elevation",
                valueMm = heights.wallCabinetElevationMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = true,
                minMm = 0.0,
                maxMm = (heights.ceilingHeightMm - heights.wallCabinetHeightMm).coerceAtLeast(0.0),
                tagPrefix = "default_elevation_wall_cabinet",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(wallCabinetElevationMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Toilet",
                valueMm = heights.toiletHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_toilet",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(toiletHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Sink",
                valueMm = heights.sinkHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_sink",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(sinkHeightMm = v) } }
            )
            DefaultHeightStepperRow(
                label = "Bathtub",
                valueMm = heights.bathHeightMm,
                unitSystem = unit,
                decimals = decimals,
                allowZero = false,
                minMm = 50.0,
                maxMm = heights.ceilingHeightMm,
                tagPrefix = "default_height_bath",
                onCommitMm = { v -> onUpdateDefaultHeights { it.copy(bathHeightMm = v) } }
            )

            if (isProjectScope && onApplyToExisting != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Button(
                    onClick = {
                        onApplyToExisting()
                        appliedFeedback = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("apply_default_heights_to_existing_button")
                ) {
                    Icon(Icons.Rounded.DoneAll, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (appliedFeedback) "Applied to existing items"
                        else "Apply to existing"
                    )
                }
            }
        }
    }
}

@Composable
private fun DefaultHeightStepperRow(
    label: String,
    valueMm: Double,
    unitSystem: UnitSystem,
    decimals: Int,
    allowZero: Boolean,
    minMm: Double,
    maxMm: Double,
    tagPrefix: String,
    onCommitMm: (Double) -> Unit
) {
    val stepMm = GeometryEngine.stepperIncrementMm(unitSystem, fine = false)
    var text by remember(valueMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(valueMm, unitSystem, decimals))
    }
    var errorMsg by remember(valueMm, unitSystem) { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val next = (valueMm - stepMm).coerceIn(minMm, maxMm.coerceAtLeast(minMm))
                    text = GeometryEngine.formatNumericLength(next, unitSystem, decimals)
                    errorMsg = null
                    onCommitMm(next)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${tagPrefix}_minus")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label")
            }
            OutlinedTextField(
                value = text,
                onValueChange = { raw ->
                    text = raw
                    val parsed = GeometryEngine.parseSignedLengthInputToMm(raw, unitSystem)
                    when {
                        parsed == null -> errorMsg = "Enter a valid value"
                        !allowZero && parsed <= 0.0 -> errorMsg = "Must be > 0"
                        allowZero && parsed < 0.0 -> errorMsg = "Must be ≥ 0"
                        parsed > maxMm + 0.5 -> errorMsg = "Exceeds ceiling"
                        else -> {
                            errorMsg = null
                            onCommitMm(parsed)
                        }
                    }
                },
                singleLine = true,
                isError = errorMsg != null,
                suffix = if (unitSystem != UnitSystem.FT_IN) {
                    { Text(unitSystem.suffix, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFontFamily) }
                } else null,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (unitSystem == UnitSystem.FT_IN) KeyboardType.Text else KeyboardType.Decimal
                ),
                modifier = Modifier
                    .width(106.dp)
                    .testTag("${tagPrefix}_input")
            )
            IconButton(
                onClick = {
                    val next = (valueMm + stepMm).coerceIn(minMm, maxMm.coerceAtLeast(minMm))
                    text = GeometryEngine.formatNumericLength(next, unitSystem, decimals)
                    errorMsg = null
                    onCommitMm(next)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${tagPrefix}_plus")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase $label")
            }
        }
        if (errorMsg != null) {
            Text(
                text = errorMsg!!,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 2.dp)
            )
        }
    }
}
