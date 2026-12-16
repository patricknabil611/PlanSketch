package com.example.ui.viewer3d

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.export.ExportFileManager
import com.example.geometry.GeometryEngine
import com.example.model.Project
import com.example.ui.common.planSketchChipBorder
import com.example.ui.common.planSketchChipColors
import com.example.ui.theme.LocalPlanSketchColors
import com.example.viewer3d.CameraPreset3D
import com.example.viewer3d.FloorPlan3DSceneGenerator
import com.example.viewer3d.Viewer3DOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

private const val LOCAL_HOST = "plansketch.local"
private const val VIEWER_URL = "https://$LOCAL_HOST/viewer3d.html"
private const val MAX_PNG_BYTES = 24 * 1024 * 1024 // 24 MB safety cap
private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

private class Viewer3DBridge(
    private val onReady: () -> Unit,
    private val onScreenshot: (ByteArray) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onViewerReady() {
        mainHandler.post(onReady)
    }

    @JavascriptInterface
    fun onScreenshotCaptured(base64Png: String?) {
        if (base64Png.isNullOrBlank() || base64Png.length > MAX_PNG_BYTES * 2) {
            mainHandler.post { onError("Captured PNG was empty or too large.") }
            return
        }
        val decoded = runCatching { Base64.decode(base64Png, Base64.DEFAULT) }.getOrNull()
        if (decoded == null || decoded.size < PNG_MAGIC.size || decoded.size > MAX_PNG_BYTES) {
            mainHandler.post { onError("Invalid PNG data returned by 3D renderer.") }
            return
        }
        for (i in PNG_MAGIC.indices) {
            if (decoded[i] != PNG_MAGIC[i]) {
                mainHandler.post { onError("Screenshot did not match PNG format.") }
                return
            }
        }
        mainHandler.post { onScreenshot(decoded) }
    }

    @JavascriptInterface
    fun onViewerError(message: String?) {
        val safeMsg = message?.take(180)?.ifBlank { null } ?: "3D viewer error."
        mainHandler.post { onError(safeMsg) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FloorPlan3DViewer(
    project: Project,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var options by remember { mutableStateOf(Viewer3DOptions()) }
    var isViewerReady by remember { mutableStateOf(false) }
    var isCapturingPng by remember { mutableStateOf(false) }
    var viewerError by remember { mutableStateOf<String?>(null) }
    var statusToast by remember { mutableStateOf<String?>(null) }
    var capturedPngBytes by remember { mutableStateOf<ByteArray?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Always regenerate 3D scene JSON directly from the 2D single source of truth
    val sceneBase64 = remember(project) {
        val json = FloorPlan3DSceneGenerator.toJson(project)
        Base64.encodeToString(json.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
    }
    val wallHeightFormatted = remember(project.settings.defaultWallHeightMm, project.settings.unitSystem, project.settings.dimensionDecimals) {
        GeometryEngine.formatLength(
            project.settings.defaultWallHeightMm,
            project.settings.unitSystem,
            project.settings.dimensionDecimals
        )
    }

    // Auto-clear status toast
    LaunchedEffect(statusToast) {
        if (statusToast != null) {
            delay(3000L)
            statusToast = null
        }
    }

    // Push regenerated scene to Three.js whenever the 2D project updates or viewer mounts
    LaunchedEffect(isViewerReady, sceneBase64) {
        if (!isViewerReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript(
            "window.PlanSketch3D && window.PlanSketch3D.loadSceneBase64('$sceneBase64');",
            null
        )
    }

    // Push display options cleanly whenever toggled
    LaunchedEffect(isViewerReady, options.transparentWalls) {
        if (!isViewerReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript(
            "window.PlanSketch3D && window.PlanSketch3D.setWallTransparency(${options.transparentWalls});",
            null
        )
    }
    LaunchedEffect(isViewerReady, options.showRoomLabels) {
        if (!isViewerReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript(
            "window.PlanSketch3D && window.PlanSketch3D.setRoomLabels(${options.showRoomLabels});",
            null
        )
    }
    LaunchedEffect(isViewerReady, options.nightMode) {
        if (!isViewerReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript(
            "window.PlanSketch3D && window.PlanSketch3D.setNightMode(${options.nightMode});",
            null
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.evaluateJavascript("window.PlanSketch3D && window.PlanSketch3D.dispose();", null)
                }
                wv.removeJavascriptInterface("AndroidBridge")
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("threejs_3d_webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false

                    val bridge = Viewer3DBridge(
                        onReady = {
                            viewerError = null
                            isViewerReady = true
                        },
                        onScreenshot = { pngBytes ->
                            isCapturingPng = false
                            capturedPngBytes = pngBytes
                        },
                        onError = { err ->
                            isCapturingPng = false
                            viewerError = err
                        }
                    )
                    addJavascriptInterface(bridge, "AndroidBridge")

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val host = request?.url?.host
                            return host != LOCAL_HOST
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val uri = request?.url ?: return null
                            if (uri.scheme == "https" && uri.host == LOCAL_HOST && uri.path == "/viewer3d.html") {
                                return runCatching {
                                    val stream = ctx.assets.open("viewer3d.html")
                                    WebResourceResponse("text/html", "UTF-8", stream)
                                }.getOrNull()
                            }
                            return super.shouldInterceptRequest(view, request)
                        }
                    }

                    webViewRef = this
                    loadUrl(VIEWER_URL)
                }
            }
        )

        // Subtle read-only + wall height pill and status toast stacked cleanly below the 2D/3D switch
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 74.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 3.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ViewInAr,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${stringResource(R.string.viewer3d_readonly_hint)} · Wall height $wallHeightFormatted",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            statusToast?.let { toast ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f),
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = toast,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Loading indicator while Three.js initializes
        if (!isViewerReady && viewerError == null) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Building 3D model…",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Error card if Three.js failed to load
        viewerError?.let { err ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(18.dp)
                ) {
                    Text(
                        text = "3D Viewer Notice",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    OutlinedButton(
                        onClick = {
                            viewerError = null
                            isViewerReady = false
                            webViewRef?.loadUrl(VIEWER_URL)
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer3d_retry_button")
                    ) {
                        Text("Retry")
                    }
                }
            }
        }

        // Walkthrough eye-level step controls (1.6 m) positioned cleanly between top pill and bottom deck
        if (options.preset == CameraPreset3D.WALKTHROUGH && isViewerReady) {
            WalkthroughStepPad(
                onStep = { forwardM, strafeM ->
                    webViewRef?.evaluateJavascript(
                        "window.PlanSketch3D && window.PlanSketch3D.walkStep($forwardM, $strafeM);",
                        null
                    )
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
            )
        }

        // Floating Bottom 3D Control Deck
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            // Subtle gesture hint
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = if (options.preset == CameraPreset3D.WALKTHROUGH) {
                        "Eye level 1.6 m · 1 finger look · 2 fingers walk & move"
                    } else {
                        "1 finger orbit · 2 fingers pan & zoom"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 5.dp
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    // Row 1: Camera Presets (Isometric, Top, Walkthrough 1.6 m) in segmented pill
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = LocalPlanSketchColors.current.segmentedBackground
                    ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(4.dp)
                    ) {
                        PresetButton(
                            label = stringResource(R.string.viewer3d_preset_iso),
                            icon = Icons.Outlined.ViewInAr,
                            selected = options.preset == CameraPreset3D.ISOMETRIC,
                            testTagName = "preset_3d_isometric",
                            onClick = {
                                options = options.copy(preset = CameraPreset3D.ISOMETRIC)
                                webViewRef?.evaluateJavascript(
                                    "window.PlanSketch3D && window.PlanSketch3D.setPreset('isometric');",
                                    null
                                )
                            }
                        )
                        PresetButton(
                            label = stringResource(R.string.viewer3d_preset_top),
                            icon = Icons.Rounded.Map,
                            selected = options.preset == CameraPreset3D.TOP,
                            testTagName = "preset_3d_top",
                            onClick = {
                                options = options.copy(preset = CameraPreset3D.TOP)
                                webViewRef?.evaluateJavascript(
                                    "window.PlanSketch3D && window.PlanSketch3D.setPreset('top');",
                                    null
                                )
                            }
                        )
                        PresetButton(
                            label = stringResource(R.string.viewer3d_preset_walk),
                            icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                            selected = options.preset == CameraPreset3D.WALKTHROUGH,
                            testTagName = "preset_3d_walkthrough",
                            onClick = {
                                options = options.copy(preset = CameraPreset3D.WALKTHROUGH)
                                webViewRef?.evaluateJavascript(
                                    "window.PlanSketch3D && window.PlanSketch3D.setPreset('walkthrough');",
                                    null
                                )
                            }
                        )
                    }
                    }

                    // Row 2: Wall Transparency, Floating Labels, Day/Night Lighting, HD PNG Export
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = options.transparentWalls,
                            onClick = { options = options.copy(transparentWalls = !options.transparentWalls) },
                            label = { Text(stringResource(R.string.viewer3d_opt_transparent)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (options.transparentWalls) Icons.Rounded.Layers else Icons.Outlined.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = planSketchChipColors(),
                            border = planSketchChipBorder(options.transparentWalls),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_3d_wall_transparency")
                        )

                        FilterChip(
                            selected = options.showRoomLabels,
                            onClick = { options = options.copy(showRoomLabels = !options.showRoomLabels) },
                            label = { Text(stringResource(R.string.viewer3d_opt_labels)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Label,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = planSketchChipColors(),
                            border = planSketchChipBorder(options.showRoomLabels),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_3d_room_labels")
                        )

                        FilterChip(
                            selected = options.nightMode,
                            onClick = { options = options.copy(nightMode = !options.nightMode) },
                            label = {
                                Text(
                                    stringResource(
                                        if (options.nightMode) R.string.viewer3d_opt_night
                                        else R.string.viewer3d_opt_day
                                    )
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (options.nightMode) Icons.Outlined.NightsStay else Icons.Outlined.LightMode,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = planSketchChipColors(),
                            border = planSketchChipBorder(options.nightMode),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_3d_lighting_mode")
                        )

                        Button(
                            onClick = {
                                if (!isViewerReady || isCapturingPng) return@Button
                                isCapturingPng = true
                                webViewRef?.evaluateJavascript(
                                    "window.PlanSketch3D && window.PlanSketch3D.captureHdPng(2560);",
                                    null
                                )
                            },
                            enabled = isViewerReady && !isCapturingPng,
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("export_3d_hd_png_button")
                        ) {
                            if (isCapturingPng) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoCamera,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.viewer3d_export_png),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }
    }

    // HD PNG Screenshot Preview & Save/Share Dialog
    capturedPngBytes?.let { pngBytes ->
        val previewBitmap = remember(pngBytes) {
            runCatching { BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size) }.getOrNull()
        }
        DisposableEffect(previewBitmap) {
            onDispose {
                if (previewBitmap != null && !previewBitmap.isRecycled) {
                    previewBitmap.recycle()
                }
            }
        }
        AlertDialog(
            onDismissRequest = { capturedPngBytes = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.viewer3d_screenshot_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    previewBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "3D HD PNG preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Text(
                            text = "Resolution: ${bmp.width} × ${bmp.height} px (HD PNG)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val res = ExportFileManager.savePngBytesToGallery(context, project.name, pngBytes)
                                    capturedPngBytes = null
                                    statusToast = res.getOrElse { "Save failed: ${it.message}" }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("save_3d_gallery_button")
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Gallery", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val res = ExportFileManager.savePngBytesToDownloads(context, project.name, pngBytes)
                                    capturedPngBytes = null
                                    statusToast = res.getOrElse { "Save failed: ${it.message}" }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("save_3d_downloads_button")
                        ) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Downloads", maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val res = ExportFileManager.exportPngBytesForSharing(context, project.name, pngBytes)
                            capturedPngBytes = null
                            res.onSuccess { shareFile ->
                                withContext(Dispatchers.Main) {
                                    ExportFileManager.launchShareSheet(context, shareFile)
                                }
                            }.onFailure { err ->
                                statusToast = "Share failed: ${err.message}"
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("share_3d_png_button")
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.export_action_share))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { capturedPngBytes = null },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun PresetButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTagName: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTagName)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WalkthroughStepPad(
    onStep: (forwardM: Double, strafeM: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(4.dp)
        ) {
            IconButton(
                onClick = { onStep(0.65, 0.0) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("walk_forward_button")
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Walk forward")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onStep(0.0, -0.55) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("walk_left_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Step left")
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = { onStep(0.0, 0.55) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("walk_right_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Step right")
                }
            }
            IconButton(
                onClick = { onStep(-0.65, 0.0) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("walk_backward_button")
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Walk backward")
            }
        }
    }
}
