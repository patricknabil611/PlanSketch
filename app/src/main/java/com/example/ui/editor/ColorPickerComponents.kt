package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
import com.example.ui.theme.BoardBackgroundEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.planSketchInputColors
import kotlin.math.roundToInt

/**
 * Compact inline figure colour control used inside the element options panel and multi-select bar.
 * Provides preset swatches, recent colours, custom HEX picker toggle, optional fill opacity slider,
 * "Apply to all of this type", and "Reset to default".
 */
@Composable
fun FigureColorControlsSection(
    selectedColorArgb: Long,
    swatches: List<Pair<String, Long>> = ArchitecturalPalette.figureSwatches,
    recentColors: List<Long> = emptyList(),
    showOpacitySlider: Boolean = false,
    fillOpacity: Float = 1f,
    onSelectColor: (Long) -> Unit,
    onFillOpacityChange: ((Float) -> Unit)? = null,
    onApplyToAllOfType: (() -> Unit)? = null,
    applyAllLabel: String = stringResource(R.string.color_apply_all_type),
    onResetToDefault: (() -> Unit)? = null,
    testTagPrefix: String = "figure_color",
    modifier: Modifier = Modifier
) {
    var showHexEditor by remember { mutableStateOf(false) }
    var hexInput by remember(selectedColorArgb) {
        mutableStateOf(ArchitecturalPalette.formatHex(selectedColorArgb))
    }
    val parsedHex = remember(hexInput) { ArchitecturalPalette.parseHex(hexInput) }
    val selectedOpaque = ArchitecturalPalette.opaqueOf(selectedColorArgb)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Preset swatches + HEX toggle chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            swatches.forEach { (name, argb) ->
                val opaqueSwatch = ArchitecturalPalette.opaqueOf(argb)
                val isSelected = opaqueSwatch == selectedOpaque
                ColorSwatchCircle(
                    colorArgb = opaqueSwatch,
                    label = name,
                    isSelected = isSelected,
                    onClick = { onSelectColor(argb) },
                    testTag = "${testTagPrefix}_swatch_${ArchitecturalPalette.formatHex(opaqueSwatch).removePrefix("#")}"
                )
            }

            // Custom HEX toggle pill
            Surface(
                onClick = { showHexEditor = !showHexEditor },
                shape = RoundedCornerShape(12.dp),
                color = if (showHexEditor) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTagPrefix}_hex_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.color_custom_hex_label),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "HEX",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Recent colours row (only when recent colours exist)
        if (recentColors.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp)
                )
                recentColors.take(8).forEachIndexed { idx, recentArgb ->
                    val opaqueRecent = ArchitecturalPalette.opaqueOf(recentArgb)
                    ColorSwatchCircle(
                        colorArgb = opaqueRecent,
                        label = "Recent ${ArchitecturalPalette.formatHex(opaqueRecent)}",
                        isSelected = opaqueRecent == selectedOpaque,
                        onClick = { onSelectColor(opaqueRecent) },
                        testTag = "${testTagPrefix}_recent_$idx"
                    )
                }
            }
        }

        // Expandable Custom HEX input row
        if (showHexEditor) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val previewArgb = parsedHex ?: selectedOpaque
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(previewArgb))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        if (raw.length <= 9) hexInput = raw.uppercase()
                    },
                    label = { Text(stringResource(R.string.color_custom_hex_label), maxLines = 1) },
                    placeholder = { Text("#0B6E66") },
                    singleLine = true,
                    isError = hexInput.isNotBlank() && parsedHex == null,
                    colors = planSketchInputColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${testTagPrefix}_hex_input")
                )
                Button(
                    onClick = {
                        parsedHex?.let { valid ->
                            onSelectColor(valid)
                            showHexEditor = false
                        }
                    },
                    enabled = parsedHex != null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${testTagPrefix}_hex_apply")
                ) {
                    Text("Set")
                }
            }
        }

        // Optional Fill Opacity slider (for rooms & furniture fills)
        if (showOpacitySlider && onFillOpacityChange != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.color_fill_opacity_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = fillOpacity.coerceIn(0.05f, 1f),
                    onValueChange = { onFillOpacityChange(it.coerceIn(0.05f, 1f)) },
                    valueRange = 0.05f..1f,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${testTagPrefix}_opacity_slider")
                )
                Text(
                    text = "${(fillOpacity.coerceIn(0.05f, 1f) * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.widthIn(min = 36.dp)
                )
            }
        }

        // Batch / Reset actions row
        if (onApplyToAllOfType != null || onResetToDefault != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onApplyToAllOfType != null) {
                    Surface(
                        onClick = onApplyToAllOfType,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("${testTagPrefix}_apply_all_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DoneAll,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = applyAllLabel,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (onResetToDefault != null) {
                    Surface(
                        onClick = onResetToDefault,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("${testTagPrefix}_reset_default_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.color_reset_default),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ColorSwatchCircle(
    colorArgb: Long,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val opaque = ArchitecturalPalette.opaqueOf(colorArgb)
    val checkTint = Color(BoardBackgroundEngine.readableTextOn(opaque))
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .semantics {
                this.role = Role.RadioButton
                this.selected = isSelected
                this.contentDescription = label
            }
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(opaque))
                .border(
                    width = if (isSelected) 2.5.dp else 1.2.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = CircleShape
                )
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Dialog opened from the drawing toolbar's Colour button.
 * Sets the active colour for the next figure drawn/placed and shows recent colours,
 * preset swatches, custom HEX entry, and quick access to Board Background.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrawingColorPickerDialog(
    activeDrawColorArgb: Long?,
    recentColors: List<Long>,
    currentBoardPreset: BoardBackgroundPreset,
    currentBoardColorArgb: Long,
    onSelectDrawColor: (Long?) -> Unit,
    onOpenBoardBackgroundPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    var hexInput by remember(activeDrawColorArgb) {
        mutableStateOf(
            activeDrawColorArgb?.let { ArchitecturalPalette.formatHex(it) } ?: "#0B6E66"
        )
    }
    val parsedHex = remember(hexInput) { ArchitecturalPalette.parseHex(hexInput) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .testTag("drawing_color_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    activeDrawColorArgb?.let { Color(ArchitecturalPalette.opaqueOf(it)) }
                                        ?: MaterialTheme.colorScheme.primaryContainer
                                )
                                .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        ) {
                            if (activeDrawColorArgb == null) {
                                Icon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Next Figure Colour",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = activeDrawColorArgb?.let {
                                    "Active: ${ArchitecturalPalette.formatHex(it)}"
                                } ?: "Using each tool's default colour",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_drawing_color_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close_inspector)
                        )
                    }
                }

                // Recent colours
                if (recentColors.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.color_recent_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            recentColors.forEachIndexed { idx, argb ->
                                val opaque = ArchitecturalPalette.opaqueOf(argb)
                                ColorSwatchCircle(
                                    colorArgb = opaque,
                                    label = "Recent ${ArchitecturalPalette.formatHex(opaque)}",
                                    isSelected = activeDrawColorArgb?.let { ArchitecturalPalette.opaqueOf(it) } == opaque,
                                    onClick = {
                                        onSelectDrawColor(opaque)
                                        onDismiss()
                                    },
                                    testTag = "drawing_recent_color_$idx"
                                )
                            }
                        }
                    }
                }

                // Preset swatches
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.color_presets_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ArchitecturalPalette.figureSwatches.forEach { (name, argb) ->
                            val opaque = ArchitecturalPalette.opaqueOf(argb)
                            ColorSwatchCircle(
                                colorArgb = opaque,
                                label = name,
                                isSelected = activeDrawColorArgb?.let { ArchitecturalPalette.opaqueOf(it) } == opaque,
                                onClick = {
                                    onSelectDrawColor(opaque)
                                    onDismiss()
                                },
                                testTag = "drawing_preset_${ArchitecturalPalette.formatHex(opaque).removePrefix("#")}"
                            )
                        }
                    }
                }

                // Custom HEX input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(parsedHex ?: 0xFF0B6E66L))
                            .border(1.2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { if (it.length <= 9) hexInput = it.uppercase() },
                        label = { Text(stringResource(R.string.color_custom_hex_label)) },
                        singleLine = true,
                        isError = hexInput.isNotBlank() && parsedHex == null,
                        colors = planSketchInputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drawing_color_hex_input")
                    )
                    Button(
                        onClick = {
                            parsedHex?.let {
                                onSelectDrawColor(it)
                                onDismiss()
                            }
                        },
                        enabled = parsedHex != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("drawing_color_hex_apply")
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer: Tool Default + Quick link to Board Background
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            onSelectDrawColor(null)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("drawing_color_reset_default")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.color_use_tool_default))
                    }

                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenBoardBackgroundPicker()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_board_bg_from_color_picker")
                    ) {
                        val boardSwatch = if (currentBoardPreset == BoardBackgroundPreset.CUSTOM) {
                            currentBoardColorArgb
                        } else {
                            currentBoardPreset.defaultColorArgb
                        }
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(boardSwatch))
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Board: ${currentBoardPreset.displayName}", maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Dialog for selecting the per-project drafting board background:
 * White (default), Cream, Light Grey, Mint, Dark, Blueprint, and Custom HEX picker.
 */
@Composable
fun BoardBackgroundPickerDialog(
    currentPreset: BoardBackgroundPreset,
    currentCustomColorArgb: Long,
    onSelectBackground: (BoardBackgroundPreset, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    var hexInput by remember(currentCustomColorArgb) {
        mutableStateOf(ArchitecturalPalette.formatHex(currentCustomColorArgb))
    }
    val parsedHex = remember(hexInput) { ArchitecturalPalette.parseHex(hexInput) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .testTag("board_background_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.board_bg_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.board_bg_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_board_background_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close_inspector)
                        )
                    }
                }

                // 6 Presets in 2 rows of 3
                val presets = listOf(
                    BoardBackgroundPreset.WHITE,
                    BoardBackgroundPreset.CREAM,
                    BoardBackgroundPreset.LIGHT_GREY,
                    BoardBackgroundPreset.MINT,
                    BoardBackgroundPreset.DARK,
                    BoardBackgroundPreset.BLUEPRINT
                )
                presets.chunked(3).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            BoardBackgroundPresetTile(
                                preset = preset,
                                selected = currentPreset == preset,
                                onClick = {
                                    onSelectBackground(preset, null)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Custom HEX board background section
                Text(
                    text = stringResource(R.string.board_bg_custom_hex),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val previewColors = remember(parsedHex, currentCustomColorArgb) {
                        BoardBackgroundEngine.resolveCanvasColors(
                            BoardBackgroundPreset.CUSTOM,
                            parsedHex ?: currentCustomColorArgb
                        )
                    }
                    // Live mini drafting preview showing adaptive grid & line contrast
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (currentPreset == BoardBackgroundPreset.CUSTOM) 2.dp else 1.dp,
                                color = if (currentPreset == BoardBackgroundPreset.CUSTOM) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(previewColors.canvasBackground)
                            val step = size.width / 4f
                            for (i in 1..3) {
                                drawLine(previewColors.gridMinor, Offset(step * i, 0f), Offset(step * i, size.height), 1.5f)
                                drawLine(previewColors.gridMinor, Offset(0f, step * i), Offset(size.width, step * i), 1.5f)
                            }
                            drawLine(
                                previewColors.defaultWallOnCanvas,
                                Offset(size.width * 0.2f, size.height * 0.3f),
                                Offset(size.width * 0.8f, size.height * 0.3f),
                                4f
                            )
                            drawLine(
                                previewColors.defaultWallOnCanvas,
                                Offset(size.width * 0.2f, size.height * 0.3f),
                                Offset(size.width * 0.2f, size.height * 0.75f),
                                4f
                            )
                        }
                    }
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { if (it.length <= 9) hexInput = it.uppercase() },
                        label = { Text("HEX") },
                        placeholder = { Text("#1E293B") },
                        singleLine = true,
                        isError = hexInput.isNotBlank() && parsedHex == null,
                        colors = planSketchInputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("board_bg_custom_hex_input")
                    )
                    Button(
                        onClick = {
                            parsedHex?.let { valid ->
                                onSelectBackground(BoardBackgroundPreset.CUSTOM, valid)
                                onDismiss()
                            }
                        },
                        enabled = parsedHex != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("board_bg_custom_apply")
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                }
            }
        }
    }
}

@Composable
fun BoardBackgroundPresetTile(
    preset: BoardBackgroundPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewColors = remember(preset) { BoardBackgroundEngine.resolveCanvasColors(preset) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                this.selected = selected
                this.role = Role.RadioButton
            }
            .testTag("board_bg_preset_${preset.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(previewColors.canvasBackground)
                    val step = size.height / 3f
                    var x = step
                    while (x < size.width) {
                        drawLine(previewColors.gridMinor, Offset(x, 0f), Offset(x, size.height), 1.2f)
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(previewColors.gridMinor, Offset(0f, y), Offset(size.width, y), 1.2f)
                        y += step
                    }
                    // Mini room corner in default wall colour
                    drawLine(
                        previewColors.defaultWallOnCanvas,
                        Offset(size.width * 0.22f, size.height * 0.28f),
                        Offset(size.width * 0.78f, size.height * 0.28f),
                        3.5f
                    )
                    drawLine(
                        previewColors.defaultWallOnCanvas,
                        Offset(size.width * 0.22f, size.height * 0.28f),
                        Offset(size.width * 0.22f, size.height * 0.76f),
                        3.5f
                    )
                    drawLine(
                        previewColors.windowAccent,
                        Offset(size.width * 0.56f, size.height * 0.28f),
                        Offset(size.width * 0.74f, size.height * 0.28f),
                        3.5f
                    )
                }
            }
            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
