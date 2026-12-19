package com.example.ui.export

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.export.ExportBackgroundStyle
import com.example.export.ExportFileManager
import com.example.export.ExportOptions
import com.example.export.ExportOutputFormat
import com.example.export.ExportResolutionPreset
import com.example.export.FloorPlanExportRenderer
import com.example.export.PdfOrientation
import com.example.export.PdfPaperSize
import com.example.model.Project
import com.example.ui.common.PlanSketchSegmentedRow
import com.example.ui.common.planSketchChipBorder
import com.example.ui.common.planSketchChipColors
import com.example.ui.common.planSketchSwitchColors
import com.example.ui.theme.BoardBackgroundEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportScreen(
    project: Project,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var options by remember(project.id) {
        mutableStateOf(
            ExportOptions(
                showGrid = project.settings.showGrid,
                showDimensions = project.settings.showDimensionLabels,
                showRoomNamesAndAreas = project.settings.showRoomAreas,
                titleBlockProjectName = project.name
            )
        )
    }
    var customWidthInput by remember(project.id) { mutableStateOf(options.customWidthPx.toString()) }
    var isExporting by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Render crisp offscreen preview whenever project or export options change
    LaunchedEffect(project, options) {
        val rendered = withContext(Dispatchers.Default) {
            FloorPlanExportRenderer.renderPreviewBitmap(project, options, maxSidePx = 960)
        }
        previewBitmap = rendered
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap = null
        }
    }

    val outputSummary = remember(project, options) {
        if (options.format == ExportOutputFormat.PDF) {
            val (mmW, mmH) = options.resolvedPdfSizeMm()
            val (ptW, ptH) = options.resolvedPdfSizePt()
            val metrics = FloorPlanExportRenderer.computeLayoutMetrics(
                project = project,
                options = options,
                canvasWidth = ptW.toFloat(),
                canvasHeight = ptH.toFloat(),
                physicalPageWidthMm = mmW
            )
            "${options.paperSize.label} ${options.orientation.label} · ${mmW.toInt()}×${mmH.toInt()} mm · Vector · Scale ${metrics.autoScaleLabel}"
        } else {
            val (pxW, pxH) = FloorPlanExportRenderer.computePngDimensions(project, options)
            val metrics = FloorPlanExportRenderer.computeLayoutMetrics(
                project = project,
                options = options,
                canvasWidth = pxW.toFloat(),
                canvasHeight = pxH.toFloat(),
                physicalPageWidthMm = null
            )
            "$pxW × $pxH px · PNG · Scale ${metrics.autoScaleLabel}"
        }
    }

    val autoScaleHint = remember(project, options) {
        if (options.format == ExportOutputFormat.PDF) {
            val (mmW, _) = options.resolvedPdfSizeMm()
            val (ptW, ptH) = options.resolvedPdfSizePt()
            FloorPlanExportRenderer.computeLayoutMetrics(project, options, ptW.toFloat(), ptH.toFloat(), mmW).autoScaleLabel
        } else {
            val (pxW, pxH) = FloorPlanExportRenderer.computePngDimensions(project, options)
            FloorPlanExportRenderer.computeLayoutMetrics(project, options, pxW.toFloat(), pxH.toFloat(), null).autoScaleLabel
        }
    }

    fun runExportAction(action: suspend () -> Result<String>) {
        if (isExporting) return
        scope.launch {
            isExporting = true
            val result = action()
            isExporting = false
            result.fold(
                onSuccess = { msg ->
                    if (msg.isNotEmpty()) snackbarHostState.showSnackbar(msg)
                },
                onFailure = { err ->
                    snackbarHostState.showSnackbar("Export failed: ${err.localizedMessage ?: "Unknown error"}")
                }
            )
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                                .testTag("export_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.export_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = outputSummary,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }
            }
        },
        bottomBar = {
            ExportActionFooter(
                format = options.format,
                isExporting = isExporting,
                onShare = {
                    runExportAction {
                        val fileRes = ExportFileManager.exportToCacheForSharing(context, project, options)
                        fileRes.map { shareFile ->
                            ExportFileManager.launchShareSheet(context, shareFile)
                            ""
                        }
                    }
                },
                onSaveGallery = {
                    runExportAction {
                        ExportFileManager.saveToGallery(context, project, options)
                    }
                },
                onSaveDownloads = {
                    runExportAction {
                        ExportFileManager.saveToDownloads(context, project, options)
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 820.dp
            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        ExportLivePreviewCard(
                            bitmap = previewBitmap,
                            isTransparentBg = options.backgroundStyle == ExportBackgroundStyle.TRANSPARENT,
                            caption = outputSummary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ExportControlsColumn(
                            project = project,
                            options = options,
                            customWidthInput = customWidthInput,
                            autoScaleHint = autoScaleHint,
                            onOptionsChange = { options = it },
                            onCustomWidthChange = { raw ->
                                customWidthInput = raw
                                raw.toIntOrNull()?.let { parsed ->
                                    options = options.copy(
                                        resolutionPreset = ExportResolutionPreset.CUSTOM,
                                        customWidthPx = parsed.coerceIn(
                                            ExportOptions.MIN_CUSTOM_WIDTH_PX,
                                            ExportOptions.MAX_CUSTOM_WIDTH_PX
                                        )
                                    )
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 620.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ExportLivePreviewCard(
                            bitmap = previewBitmap,
                            isTransparentBg = options.backgroundStyle == ExportBackgroundStyle.TRANSPARENT,
                            caption = outputSummary,
                            modifier = Modifier.fillMaxWidth()
                        )
                        ExportControlsColumn(
                            project = project,
                            options = options,
                            customWidthInput = customWidthInput,
                            autoScaleHint = autoScaleHint,
                            onOptionsChange = { options = it },
                            onCustomWidthChange = { raw ->
                                customWidthInput = raw
                                raw.toIntOrNull()?.let { parsed ->
                                    options = options.copy(
                                        resolutionPreset = ExportResolutionPreset.CUSTOM,
                                        customWidthPx = parsed.coerceIn(
                                            ExportOptions.MIN_CUSTOM_WIDTH_PX,
                                            ExportOptions.MAX_CUSTOM_WIDTH_PX
                                        )
                                    )
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun ExportLivePreviewCard(
    bitmap: Bitmap?,
    isTransparentBg: Boolean,
    caption: String,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = modifier.testTag("export_preview_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE SHEET PREVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Offscreen render",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 190.dp, max = 320.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isTransparentBg) {
                    CheckerboardBackdrop(modifier = Modifier.matchParentSize())
                }
                if (bitmap != null && !bitmap.isRecycled) {
                    val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.45f, 2.4f)
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Floor plan export preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .padding(10.dp)
                            .aspectRatio(aspect, matchHeightConstraintsFirst = false)
                            .fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }

            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CheckerboardBackdrop(modifier: Modifier = Modifier) {
    val light = Color(0xFFF1F5F9)
    val dark = Color(0xFFCBD5E1)
    Canvas(modifier = modifier) {
        val cell = 14.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        drawRect(light)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((r + c) % 2 == 1) {
                    drawRect(
                        color = dark,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportControlsColumn(
    project: Project,
    options: ExportOptions,
    customWidthInput: String,
    autoScaleHint: String,
    onOptionsChange: (ExportOptions) -> Unit,
    onCustomWidthChange: (String) -> Unit
) {
    // 1. Format & Resolution / PDF Page Setup
    ExportSectionCard(title = "Format & Output Size") {
        PlanSketchSegmentedRow(
            items = ExportOutputFormat.entries.map { fmt ->
                Triple(fmt.label, options.format == fmt, "export_format_${fmt.name.lowercase()}")
            },
            onSelect = { idx ->
                onOptionsChange(options.copy(format = ExportOutputFormat.entries[idx]))
            }
        )

        if (options.format == ExportOutputFormat.PNG) {
            Text(
                text = "Resolution (offscreen canvas)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExportResolutionPreset.entries.forEach { preset ->
                    val isSelected = options.resolutionPreset == preset
                    FilterChip(
                        selected = isSelected,
                        onClick = { onOptionsChange(options.copy(resolutionPreset = preset)) },
                        label = { Text(preset.label) },
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchChipColors(),
                        border = planSketchChipBorder(isSelected),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("export_res_${preset.name.lowercase()}")
                    )
                }
            }
            AnimatedVisibility(visible = options.resolutionPreset == ExportResolutionPreset.CUSTOM) {
                OutlinedTextField(
                    value = customWidthInput,
                    onValueChange = onCustomWidthChange,
                    label = { Text("Custom width (px, 600–8192)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_custom_width_input")
                )
            }
        } else {
            Text(
                text = "Paper Size & Orientation (Vector PDF)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfPaperSize.entries.forEach { paper ->
                    val isSelected = options.paperSize == paper
                    FilterChip(
                        selected = isSelected,
                        onClick = { onOptionsChange(options.copy(paperSize = paper)) },
                        label = { Text("${paper.label} (${paper.shortEdgeMm.toInt()}×${paper.longEdgeMm.toInt()} mm)") },
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchChipColors(),
                        border = planSketchChipBorder(isSelected),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("export_paper_${paper.name.lowercase()}")
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfOrientation.entries.forEach { orient ->
                    val isSelected = options.orientation == orient
                    FilterChip(
                        selected = isSelected,
                        onClick = { onOptionsChange(options.copy(orientation = orient)) },
                        label = { Text(orient.label) },
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchChipColors(),
                        border = planSketchChipBorder(isSelected),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("export_orient_${orient.name.lowercase()}")
                    )
                }
            }
        }
    }

    // 2. Background Style (Board background default + White for printing + Transparent + Blueprint)
    ExportSectionCard(title = "Background Style") {
        val boardArgb = project.settings.resolvedBoardBackgroundArgb()
        ExportBackgroundStyle.entries.chunked(2).forEach { rowStyles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowStyles.forEach { style ->
                    val selected = options.backgroundStyle == style
                    val swatchBg = when (style) {
                        ExportBackgroundStyle.BOARD -> Color(boardArgb)
                        ExportBackgroundStyle.WHITE -> Color.White
                        ExportBackgroundStyle.TRANSPARENT -> Color(0xFFE2E8F0)
                        ExportBackgroundStyle.BLUEPRINT -> Color(0xFF0A2A54)
                    }
                    val checkTint = when (style) {
                        ExportBackgroundStyle.BOARD -> Color(BoardBackgroundEngine.readableTextOn(boardArgb))
                        ExportBackgroundStyle.BLUEPRINT -> Color.White
                        else -> Color(0xFF0F2E2B)
                    }
                    val labelText = if (style == ExportBackgroundStyle.BOARD) {
                        "Board (${project.settings.boardBackgroundPreset.displayName})"
                    } else {
                        style.label
                    }

                    Surface(
                        onClick = { onOptionsChange(options.copy(backgroundStyle = style)) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else LocalPlanSketchColors.current.inputBackground,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else LocalPlanSketchColors.current.inputBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("export_bg_${style.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(swatchBg)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = checkTint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    // 3. Layers & Architectural Overlays
    ExportSectionCard(title = "Included Layers & Annotations") {
        ExportToggleRow(
            title = "Grid lines",
            checked = options.showGrid,
            onCheckedChange = { onOptionsChange(options.copy(showGrid = it)) },
            testTag = "export_toggle_grid"
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ExportToggleRow(
            title = "Dimension labels & measurements",
            checked = options.showDimensions,
            onCheckedChange = { onOptionsChange(options.copy(showDimensions = it)) },
            testTag = "export_toggle_dimensions"
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ExportToggleRow(
            title = "Room names & areas",
            checked = options.showRoomNamesAndAreas,
            onCheckedChange = { onOptionsChange(options.copy(showRoomNamesAndAreas = it)) },
            testTag = "export_toggle_rooms"
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ExportToggleRow(
            title = "Furniture & fixtures",
            checked = options.showFurniture,
            onCheckedChange = { onOptionsChange(options.copy(showFurniture = it)) },
            testTag = "export_toggle_furniture"
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ExportToggleRow(
            title = "Scale bar",
            checked = options.showScaleBar,
            onCheckedChange = { onOptionsChange(options.copy(showScaleBar = it)) },
            testTag = "export_toggle_scale_bar"
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ExportToggleRow(
            title = "North arrow",
            checked = options.showNorthArrow,
            onCheckedChange = { onOptionsChange(options.copy(showNorthArrow = it)) },
            testTag = "export_toggle_north_arrow"
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ExportToggleRow(
            title = "Title block",
            checked = options.showTitleBlock,
            onCheckedChange = { onOptionsChange(options.copy(showTitleBlock = it)) },
            testTag = "export_toggle_title_block"
        )
    }

    // 4. Title Block Metadata
    AnimatedVisibility(visible = options.showTitleBlock) {
        ExportSectionCard(title = "Title Block Details") {
            OutlinedTextField(
                value = options.titleBlockProjectName,
                onValueChange = { onOptionsChange(options.copy(titleBlockProjectName = it)) },
                label = { Text("Project name") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = planSketchInputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_tb_project_name")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = options.titleBlockAuthor,
                    onValueChange = { onOptionsChange(options.copy(titleBlockAuthor = it)) },
                    label = { Text("Author") },
                    placeholder = { Text("Your name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_tb_author")
                )
                OutlinedTextField(
                    value = options.titleBlockDate,
                    onValueChange = { onOptionsChange(options.copy(titleBlockDate = it)) },
                    label = { Text("Date") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_tb_date")
                )
            }
            OutlinedTextField(
                value = options.titleBlockScaleOverride,
                onValueChange = { onOptionsChange(options.copy(titleBlockScaleOverride = it)) },
                label = { Text("Scale (optional override)") },
                placeholder = { Text("Auto ($autoScaleHint)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = planSketchInputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_tb_scale")
            )
        }
    }
}

@Composable
private fun ExportSectionCard(
    title: String,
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
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun ExportToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = planSketchSwitchColors(),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun ExportActionFooter(
    format: ExportOutputFormat,
    isExporting: Boolean,
    onShare: () -> Unit,
    onSaveGallery: () -> Unit,
    onSaveDownloads: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isExporting) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Rendering high-resolution ${format.label}…",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            val footerButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (format == ExportOutputFormat.PNG) {
                    OutlinedButton(
                        onClick = onSaveGallery,
                        enabled = !isExporting,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, LocalPlanSketchColors.current.inputBorder),
                        contentPadding = footerButtonPadding,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("export_save_gallery_button")
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Gallery", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }

                OutlinedButton(
                    onClick = onSaveDownloads,
                    enabled = !isExporting,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, LocalPlanSketchColors.current.inputBorder),
                    contentPadding = footerButtonPadding,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("export_save_downloads_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Downloads", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }

                Button(
                    onClick = onShare,
                    enabled = !isExporting,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = footerButtonPadding,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("export_share_button")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.export_action_share),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
