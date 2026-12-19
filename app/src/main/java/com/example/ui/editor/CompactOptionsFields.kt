package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.geometry.GeometryEngine
import com.example.model.UnitSystem
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors

/**
 * Compact numeric length/height/elevation input row with accessible 48dp `-` and `+` steppers.
 * Displays and parses values strictly in the active [unitSystem] and [decimals].
 */
@Composable
internal fun CompactStepperRow(
    label: String,
    valueText: String,
    onValueTextChange: (String) -> Unit,
    unitSystem: UnitSystem,
    decimals: Int,
    inputTag: String,
    modifier: Modifier = Modifier,
    allowZero: Boolean = false,
    fineStep: Boolean = false,
    fallbackMm: Double = 0.0,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val extColors = LocalPlanSketchColors.current
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val borderColor = when {
        !enabled -> extColors.inputBorder.copy(alpha = 0.5f)
        isFocused -> cs.primary
        else -> extColors.inputBorder
    }
    val stepMm = GeometryEngine.stepperIncrementMm(unitSystem, fine = fineStep)
    val minMm = if (allowZero) 0.0 else stepMm

    fun stepBy(deltaMm: Double) {
        val currentMm = GeometryEngine.parseSignedLengthInputToMm(valueText, unitSystem) ?: fallbackMm
        val nextMm = (currentMm + deltaMm).coerceAtLeast(minMm)
        onValueTextChange(GeometryEngine.formatNumericLength(nextMm, unitSystem, decimals))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "$label (${unitSystem.suffix})",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (enabled) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.6f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(84.dp)
        )

        IconButton(
            onClick = { stepBy(-stepMm) },
            enabled = enabled,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("${inputTag}_minus")
        ) {
            Icon(
                imageVector = Icons.Outlined.Remove,
                contentDescription = "Decrease $label",
                tint = if (enabled) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 38.dp)
                .clip(shape)
                .background(extColors.inputBackground, shape)
                .border(if (isFocused) 1.5.dp else 1.dp, borderColor, shape)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = valueText,
                onValueChange = onValueTextChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = if (enabled) cs.onSurface else cs.onSurfaceVariant,
                    fontFamily = JetBrainsMonoFontFamily,
                    textAlign = TextAlign.Center
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (unitSystem == UnitSystem.FT_IN) KeyboardType.Text else KeyboardType.Decimal
                ),
                cursorBrush = SolidColor(cs.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(inputTag)
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }

        IconButton(
            onClick = { stepBy(stepMm) },
            enabled = enabled,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("${inputTag}_plus")
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "Increase $label",
                tint = if (enabled) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }

        if (trailingContent != null) {
            trailingContent()
        }
    }
}

@Composable
internal fun OptionsValidationErrorBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("options_validation_error")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CompactPasteChip(onPaste: () -> Unit) {
    val extColors = LocalPlanSketchColors.current
    SuggestionChip(
        onClick = onPaste,
        icon = {
            Icon(
                Icons.Outlined.ContentPaste,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        },
        label = { Text("Paste", maxLines = 1, softWrap = false) },
        shape = RoundedCornerShape(12.dp),
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = extColors.inputBackground,
            labelColor = MaterialTheme.colorScheme.onSurface,
            iconContentColor = MaterialTheme.colorScheme.primary
        ),
        border = BorderStroke(1.dp, extColors.inputBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("options_paste_button")
    )
}

@Composable
internal fun CompactLabeledField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    inputTag: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    onLabelLineCount: ((Int) -> Unit)? = null,
    inputExtraSemantics: (SemanticsPropertyReceiver.() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val extColors = LocalPlanSketchColors.current
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (isFocused) cs.primary else extColors.inputBorder

    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(extColors.inputBackground, shape)
            .border(if (isFocused) 1.5.dp else 1.dp, borderColor, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isFocused) cs.primary else cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            onTextLayout = { layoutResult ->
                onLabelLineCount?.invoke(layoutResult.lineCount)
            }
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = cs.onSurface
            ),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(cs.primary),
            modifier = Modifier
                .fillMaxWidth()
                .let { base -> if (inputTag != null) base.testTag(inputTag) else base }
                .let { base -> if (inputExtraSemantics != null) base.semantics(properties = inputExtraSemantics) else base }
                .onFocusChanged { isFocused = it.isFocused }
        )
    }
}

@Composable
internal fun CompactSwatchRow(
    swatches: List<Pair<String, Long>>,
    selectedColor: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        swatches.forEach { (name, argb) ->
            val isSelected = argb == selectedColor
            val swatchColor = Color(argb).let { base ->
                if (base.alpha < 0.9f) base.copy(alpha = 0.92f) else base
            }
            val checkTint = if (swatchColor.luminance() > 0.55f) Color(0xFF1F2937) else Color.White

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { onSelect(argb) }
                    .semantics {
                        contentDescription = name
                        role = Role.RadioButton
                        selected = isSelected
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
