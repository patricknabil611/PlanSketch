package com.example.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalPlanSketchColors

/**
 * Shared teal-themed FilterChip colors so Settings, Share, Export, and Inspectors
 * all share the same PlanSketch visual language.
 */
@Composable
fun planSketchChipColors(): SelectableChipColors {
    val cs = MaterialTheme.colorScheme
    val ext = LocalPlanSketchColors.current
    return FilterChipDefaults.filterChipColors(
        containerColor = ext.inputBackground,
        labelColor = cs.onSurface,
        iconColor = cs.onSurfaceVariant,
        selectedContainerColor = cs.primary,
        selectedLabelColor = cs.onPrimary,
        selectedLeadingIconColor = cs.onPrimary,
        selectedTrailingIconColor = cs.onPrimary
    )
}

@Composable
fun planSketchChipBorder(selected: Boolean): BorderStroke {
    val cs = MaterialTheme.colorScheme
    val ext = LocalPlanSketchColors.current
    return FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = ext.inputBorder,
        selectedBorderColor = cs.primary,
        borderWidth = 1.dp,
        selectedBorderWidth = 1.dp
    )
}

@Composable
fun planSketchSwitchColors(): SwitchColors {
    val cs = MaterialTheme.colorScheme
    val ext = LocalPlanSketchColors.current
    return SwitchDefaults.colors(
        checkedThumbColor = cs.onPrimary,
        checkedTrackColor = cs.primary,
        checkedBorderColor = cs.primary,
        uncheckedThumbColor = cs.onSurfaceVariant,
        uncheckedTrackColor = ext.segmentedBackground,
        uncheckedBorderColor = ext.inputBorder
    )
}

/**
 * Reusable pill segmented control matching the 2D / 3D switch style.
 */
@Composable
fun PlanSketchSegmentedRow(
    items: List<Triple<String, Boolean, String>>, // label, selected, testTag
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalPlanSketchColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ext.segmentedBackground,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, (label, isSelected, tag) ->
                val bg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    animationSpec = tween(160),
                    label = "seg_bg_$index"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(160),
                    label = "seg_fg_$index"
                )
                Surface(
                    onClick = { onSelect(index) },
                    shape = RoundedCornerShape(18.dp),
                    color = bg,
                    shadowElevation = if (isSelected) 2.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .semantics {
                            selected = isSelected
                            role = Role.Tab
                        }
                        .testTag(tag)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
