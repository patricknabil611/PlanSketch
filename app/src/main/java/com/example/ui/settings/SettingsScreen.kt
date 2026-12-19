package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import com.example.BuildConfig
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.model.AngleSnapMode
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
import com.example.model.HandednessMode
import com.example.model.ProjectSettings
import com.example.model.SnapStep
import com.example.model.ThemeMode
import com.example.model.UnitSystem
import com.example.ui.common.planSketchChipBorder
import com.example.ui.common.planSketchChipColors
import com.example.ui.common.planSketchSwitchColors
import com.example.ui.editor.BoardBackgroundPresetTile
import com.example.ui.theme.BoardBackgroundEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    title: String,
    subtitle: String,
    settings: ProjectSettings,
    themeMode: ThemeMode,
    isProjectScope: Boolean,
    hapticsEnabled: Boolean = true,
    oneHandedMode: Boolean = true,
    handednessMode: HandednessMode = HandednessMode.RIGHT,
    onUpdateSettings: ((ProjectSettings) -> ProjectSettings) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleHaptics: ((Boolean) -> Unit)? = null,
    onToggleOneHandedMode: ((Boolean) -> Unit)? = null,
    onSelectHandednessMode: ((HandednessMode) -> Unit)? = null,
    onBack: () -> Unit,
    onStartCalibration: (() -> Unit)? = null,
    onSaveAsGlobalDefaults: (() -> Unit)? = null,
    onLoadGlobalDefaults: (() -> Unit)? = null,
    onApplyDefaultHeightsToExisting: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    var gridInputText by remember(settings.gridSizeMm, settings.unitSystem) {
        val displayVal = GeometryEngine.gridMmToDisplayValue(settings.gridSizeMm, settings.unitSystem)
        val formatted = if (kotlin.math.abs(displayVal - kotlin.math.round(displayVal)) < 0.01) {
            kotlin.math.round(displayVal).toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", displayVal).trimEnd('0').trimEnd('.')
        }
        mutableStateOf(formatted)
    }

    var thicknessText by remember(settings.defaultWallThicknessMm) {
        mutableStateOf(settings.defaultWallThicknessMm.toInt().toString())
    }
    var heightText by remember(settings.defaultWallHeightMm) {
        mutableStateOf(settings.defaultWallHeightMm.toInt().toString())
    }
    var savedDefaultsFeedback by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Unit System & Decimals
                SettingsSectionCard(
                    title = "Units & Precision",
                    icon = Icons.Outlined.Straighten
                ) {
                    Text(
                        text = "Display unit system",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Changes display only — all geometry remains stored in exact millimetres.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        UnitSystem.entries.forEach { unit ->
                            val isSelected = settings.unitSystem == unit
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    onUpdateSettings { it.copy(unitSystem = unit) }
                                },
                                label = { Text(unit.displayName) },
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchChipColors(),
                                border = planSketchChipBorder(isSelected),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("unit_chip_${unit.name.lowercase()}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column {
                            Text("Dimension decimals", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Preview: ${GeometryEngine.formatLength(3456.7, settings.unitSystem, settings.dimensionDecimals)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            (0..3).forEach { dec ->
                                val isSelected = settings.dimensionDecimals == dec
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onUpdateSettings { it.copy(dimensionDecimals = dec) } },
                                    label = { Text(dec.toString(), fontFamily = JetBrainsMonoFontFamily) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = planSketchChipColors(),
                                    border = planSketchChipBorder(isSelected),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("decimals_chip_$dec")
                                )
                            }
                        }
                    }
                }

                // 2. Calibration Tool (Project scope)
                if (isProjectScope && onStartCalibration != null) {
                    SettingsSectionCard(
                        title = "Scale Calibration",
                        icon = Icons.Outlined.Architecture
                    ) {
                        Text(
                            text = "Tap two reference points on your floor plan and enter the real-world distance between them. PlanSketch recalculates the entire plan so every wall and room matches.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onStartCalibration,
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("start_calibration_button")
                        ) {
                            Icon(Icons.Rounded.Straighten, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.calibration_start_button))
                        }
                    }
                }

                // 3. Grid Configuration
                SettingsSectionCard(
                    title = "Drafting Grid",
                    icon = Icons.Outlined.GridOn
                ) {
                    val gridUnit = GeometryEngine.gridUnitLabel(settings.unitSystem)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "1 grid square =",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        OutlinedTextField(
                            value = gridInputText,
                            onValueChange = { raw ->
                                gridInputText = raw
                                val parsed = raw.trim().replace(',', '.').toDoubleOrNull()
                                if (parsed != null && parsed > 0.0) {
                                    val mm = GeometryEngine.gridDisplayValueToMm(parsed, settings.unitSystem)
                                        .coerceIn(10.0, 10_000.0)
                                    onUpdateSettings { it.copy(gridSizeMm = mm) }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            suffix = { Text(gridUnit, fontFamily = JetBrainsMonoFontFamily) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .width(136.dp)
                                .testTag("grid_size_input")
                        )
                    }

                    // Quick grid presets
                    val presetsMm = if (settings.unitSystem == UnitSystem.FT_IN) {
                        listOf(
                            "3 in" to 3.0 * GeometryEngine.MM_PER_INCH,
                            "6 in" to 6.0 * GeometryEngine.MM_PER_INCH,
                            "12 in" to 12.0 * GeometryEngine.MM_PER_INCH,
                            "24 in" to 24.0 * GeometryEngine.MM_PER_INCH
                        )
                    } else {
                        listOf(
                            "5 cm" to 50.0,
                            "10 cm" to 100.0,
                            "25 cm" to 250.0,
                            "50 cm" to 500.0,
                            "1 m" to 1000.0
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        presetsMm.forEach { (label, mmVal) ->
                            val isSelected = kotlin.math.abs(settings.gridSizeMm - mmVal) < 1.0
                            FilterChip(
                                selected = isSelected,
                                onClick = { onUpdateSettings { it.copy(gridSizeMm = mmVal) } },
                                label = { Text(label) },
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchChipColors(),
                                border = planSketchChipBorder(isSelected),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Major grid line", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Every ${settings.majorGridEveryN} squares (${GeometryEngine.formatLength(settings.gridSizeMm * settings.majorGridEveryN, settings.unitSystem, settings.dimensionDecimals)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (settings.majorGridEveryN > 2) {
                                        onUpdateSettings { it.copy(majorGridEveryN = it.majorGridEveryN - 1) }
                                    }
                                },
                                enabled = settings.majorGridEveryN > 2,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("major_grid_minus")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease major grid interval")
                            }
                            Text(
                                text = settings.majorGridEveryN.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (settings.majorGridEveryN < 12) {
                                        onUpdateSettings { it.copy(majorGridEveryN = it.majorGridEveryN + 1) }
                                    }
                                },
                                enabled = settings.majorGridEveryN < 12,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("major_grid_plus")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase major grid interval")
                            }
                        }
                    }
                }

                // 4. Snapping (Step & Angle)
                SettingsSectionCard(
                    title = "Snapping",
                    icon = Icons.Outlined.Tune
                ) {
                    Text("Snap step", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SnapStep.entries.forEach { step ->
                            val isSelected = settings.snapStep == step
                            FilterChip(
                                selected = isSelected,
                                onClick = { onUpdateSettings { it.copy(snapStep = step) } },
                                label = { Text(step.label) },
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchChipColors(),
                                border = planSketchChipBorder(isSelected),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("snap_step_${step.name.lowercase()}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text("Angle snap", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AngleSnapMode.entries.forEach { mode ->
                            val isSelected = settings.angleSnapMode == mode
                            FilterChip(
                                selected = isSelected,
                                onClick = { onUpdateSettings { it.copy(angleSnapMode = mode) } },
                                label = { Text(mode.label) },
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchChipColors(),
                                border = planSketchChipBorder(isSelected),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("angle_snap_${mode.name.lowercase()}")
                            )
                        }
                    }
                }

                // 5. Wall Defaults (mm)
                SettingsSectionCard(
                    title = "Default Wall Dimensions",
                    icon = Icons.Outlined.Architecture
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = thicknessText,
                            onValueChange = { raw ->
                                thicknessText = raw
                                raw.toDoubleOrNull()?.takeIf { it in 40.0..800.0 }?.let { v ->
                                    onUpdateSettings { it.copy(defaultWallThicknessMm = v) }
                                }
                            },
                            label = { Text("Thickness") },
                            suffix = { Text("mm") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("default_wall_thickness_input")
                        )
                        OutlinedTextField(
                            value = heightText,
                            onValueChange = { raw ->
                                heightText = raw
                                raw.toDoubleOrNull()?.takeIf { it in 500.0..10_000.0 }?.let { v ->
                                    onUpdateSettings {
                                        it.copy(
                                            defaultWallHeightMm = v,
                                            defaultHeights = it.defaultHeights.copy(ceilingHeightMm = v)
                                        )
                                    }
                                }
                            },
                            label = { Text("Height (3D)") },
                            suffix = { Text("mm") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("default_wall_height_input")
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(100.0, 150.0, 200.0, 250.0).forEach { thick ->
                            val isSelected = kotlin.math.abs(settings.defaultWallThicknessMm - thick) < 1.0
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    thicknessText = thick.toInt().toString()
                                    onUpdateSettings { it.copy(defaultWallThicknessMm = thick) }
                                },
                                label = { Text("${thick.toInt()} mm thick") },
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchChipColors(),
                                border = planSketchChipBorder(isSelected),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }

                // 5b. Default Heights & Elevations (Rooms, Openings, Furniture)
                DefaultHeightsSettingsCard(
                    settings = settings,
                    isProjectScope = isProjectScope,
                    onUpdateDefaultHeights = { transform ->
                        onUpdateSettings { current ->
                            val nextHeights = transform(current.defaultHeights)
                            current.copy(
                                defaultWallHeightMm = nextHeights.ceilingHeightMm,
                                defaultHeights = nextHeights
                            )
                        }
                    },
                    onApplyToExisting = onApplyDefaultHeightsToExisting
                )

                // 6. Display Toggles
                SettingsSectionCard(
                    title = "Canvas Visibility",
                    icon = Icons.Outlined.Visibility
                ) {
                    SettingsSwitchRow(
                        title = "Dimension labels",
                        subtitle = "Show wall lengths and measurement line labels",
                        checked = settings.showDimensionLabels,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(showDimensionLabels = checked) } },
                        testTag = "toggle_dimension_labels"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSwitchRow(
                        title = "Room areas",
                        subtitle = "Show calculated area centered inside each room",
                        checked = settings.showRoomAreas,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(showRoomAreas = checked) } },
                        testTag = "toggle_room_areas"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSwitchRow(
                        title = "Grid",
                        subtitle = "Display minor and major drafting grid lines",
                        checked = settings.showGrid,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(showGrid = checked) } },
                        testTag = "toggle_grid"
                    )
                }

                // 6b. Sketching Board Background (per project or global default)
                SettingsSectionCard(
                    title = stringResource(R.string.board_bg_title),
                    icon = Icons.Outlined.Palette
                ) {
                    Text(
                        text = stringResource(R.string.board_bg_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val bgPresets = listOf(
                        BoardBackgroundPreset.WHITE,
                        BoardBackgroundPreset.CREAM,
                        BoardBackgroundPreset.LIGHT_GREY,
                        BoardBackgroundPreset.MINT,
                        BoardBackgroundPreset.DARK,
                        BoardBackgroundPreset.BLUEPRINT
                    )
                    bgPresets.chunked(3).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                BoardBackgroundPresetTile(
                                    preset = preset,
                                    selected = settings.boardBackgroundPreset == preset,
                                    onClick = {
                                        onUpdateSettings {
                                            it.copy(
                                                boardBackgroundPreset = preset,
                                                boardBackgroundColorArgb = preset.defaultColorArgb
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    var boardHexInput by remember(settings.boardBackgroundColorArgb) {
                        mutableStateOf(ArchitecturalPalette.formatHex(settings.boardBackgroundColorArgb))
                    }
                    val parsedBoardHex = remember(boardHexInput) { ArchitecturalPalette.parseHex(boardHexInput) }
                    val previewColors = remember(parsedBoardHex, settings.boardBackgroundColorArgb) {
                        BoardBackgroundEngine.resolveCanvasColors(
                            BoardBackgroundPreset.CUSTOM,
                            parsedBoardHex ?: settings.boardBackgroundColorArgb
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (settings.boardBackgroundPreset == BoardBackgroundPreset.CUSTOM) 2.dp else 1.dp,
                                    color = if (settings.boardBackgroundPreset == BoardBackgroundPreset.CUSTOM) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawRect(previewColors.canvasBackground)
                                val step = size.width / 3f
                                for (i in 1..2) {
                                    drawLine(previewColors.gridMinor, Offset(step * i, 0f), Offset(step * i, size.height), 1.4f)
                                    drawLine(previewColors.gridMinor, Offset(0f, step * i), Offset(size.width, step * i), 1.4f)
                                }
                                drawLine(
                                    previewColors.defaultWallOnCanvas,
                                    Offset(size.width * 0.22f, size.height * 0.35f),
                                    Offset(size.width * 0.78f, size.height * 0.35f),
                                    3.5f
                                )
                            }
                        }
                        OutlinedTextField(
                            value = boardHexInput,
                            onValueChange = { if (it.length <= 9) boardHexInput = it.uppercase() },
                            label = { Text(stringResource(R.string.board_bg_custom_hex)) },
                            singleLine = true,
                            isError = boardHexInput.isNotBlank() && parsedBoardHex == null,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_board_bg_hex_input")
                        )
                        Button(
                            onClick = {
                                parsedBoardHex?.let { customArgb ->
                                    onUpdateSettings {
                                        it.copy(
                                            boardBackgroundPreset = BoardBackgroundPreset.CUSTOM,
                                            boardBackgroundColorArgb = customArgb
                                        )
                                    }
                                }
                            },
                            enabled = parsedBoardHex != null,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_board_bg_hex_apply")
                        ) {
                            Text(stringResource(R.string.action_apply))
                        }
                    }
                }

                // 7. Haptics & Layout
                if (onToggleHaptics != null || onToggleOneHandedMode != null) {
                    SettingsSectionCard(
                        title = stringResource(R.string.settings_haptics_layout_title),
                        icon = Icons.Outlined.Draw
                    ) {
                        if (onToggleHaptics != null) {
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_haptics_title),
                                subtitle = stringResource(R.string.settings_haptics_subtitle),
                                checked = hapticsEnabled,
                                onCheckedChange = onToggleHaptics,
                                testTag = "toggle_haptics"
                            )
                        }

                        if (onToggleOneHandedMode != null) {
                            if (onToggleHaptics != null) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            SettingsSwitchRow(
                                title = stringResource(R.string.settings_one_handed_title),
                                subtitle = stringResource(R.string.settings_one_handed_subtitle),
                                checked = oneHandedMode,
                                onCheckedChange = onToggleOneHandedMode,
                                testTag = "toggle_one_handed"
                            )
                            if (oneHandedMode && onSelectHandednessMode != null) {
                                Text(
                                    text = stringResource(R.string.settings_handedness_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    HandednessMode.entries.forEach { side ->
                                        val isSelected = handednessMode == side
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = { onSelectHandednessMode(side) },
                                            label = { Text(side.label) },
                                            shape = RoundedCornerShape(16.dp),
                                            colors = planSketchChipColors(),
                                            border = planSketchChipBorder(isSelected),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("handedness_${side.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 8. Theme & Global Defaults sync
                SettingsSectionCard(
                    title = "Appearance & Defaults",
                    icon = Icons.Outlined.Palette
                ) {
                    Text("App Theme", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            val isSelected = themeMode == mode
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectThemeMode(mode) },
                                label = { Text(mode.displayName) },
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchChipColors(),
                                border = planSketchChipBorder(isSelected),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    if (isProjectScope && onSaveAsGlobalDefaults != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        OutlinedButton(
                            onClick = {
                                onSaveAsGlobalDefaults()
                                savedDefaultsFeedback = true
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, LocalPlanSketchColors.current.inputBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("save_as_global_defaults_button")
                        ) {
                            Icon(Icons.Rounded.BookmarkAdded, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (savedDefaultsFeedback) "Saved as defaults for new projects"
                                else "Save as defaults for new projects"
                            )
                        }
                        if (onLoadGlobalDefaults != null) {
                            TextButton(
                                onClick = {
                                    onLoadGlobalDefaults()
                                    savedDefaultsFeedback = false
                                },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text("Reset project to global defaults")
                            }
                        }
                    }
                }

                // 9. About
                SettingsSectionCard(
                    title = stringResource(R.string.settings_about_title),
                    icon = Icons.Outlined.Info
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_about_section"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.about_version_label, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("settings_about_version")
                            )
                            Text(
                                text = stringResource(R.string.about_source_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.about_build_number, BuildConfig.VERSION_CODE),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("settings_about_build_code")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = planSketchSwitchColors(),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        )
    }
}
