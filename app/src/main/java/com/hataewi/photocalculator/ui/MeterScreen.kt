package com.hataewi.photocalculator.ui

import android.Manifest
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import com.hataewi.photocalculator.R
import com.hataewi.photocalculator.capture.FrameSimulator
import com.hataewi.photocalculator.meter.ExposureState
import com.hataewi.photocalculator.meter.MeterMode
import com.hataewi.photocalculator.meter.Param
import com.hataewi.photocalculator.meter.Stops
import com.hataewi.photocalculator.settings.AppPrefs
import com.hataewi.photocalculator.ui.theme.Accent
import com.hataewi.photocalculator.ui.theme.Bad
import com.hataewi.photocalculator.ui.theme.Good
import com.hataewi.photocalculator.ui.theme.TextMuted
import com.hataewi.photocalculator.ui.theme.TextPrimary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val PanelColor = Color(0xFF0A0A0D)
private val PanelDivider = Color(0xFF232329)
private val Glass = Color(0x99000000)

@Composable
fun MeterScreen(
    session: MeterSession,
    prefs: AppPrefs,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val resources = context.resources
    val lifecycleOwner = context as? LifecycleOwner
    val state = session.exposure
    val snackbar = remember { SnackbarHostState() }
    var showHistogram by remember { mutableStateOf(false) }

    val frozen = session.frozen
    val previewSource = remember(frozen) { frozen?.bitmap?.let { scaleForSimulation(it) } }
    // Quantise the gain: a fraction of a stop looks identical, and re-rendering the
    // whole frame for every meter tick would burn CPU for nothing.
    val deviationStep = remember(state.deviationEv) {
        ((state.deviationEv ?: 0.0) * 10.0).roundToInt() / 10.0
    }
    val simulated = remember(previewSource, deviationStep) {
        previewSource?.let { FrameSimulator.apply(it, deviationStep) }
    }
    // While a frame is frozen the histogram describes the simulated exposure, not
    // the live camera stream.
    val simulatedHistogram = remember(simulated) {
        simulated?.let { FrameSimulator.histogram(it, step = 4) }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // The result reports the requested (fine) permission only; the user may have
        // chosen "Approximate", which grants coarse location instead.
        session.savePhoto(hasLocationPermission(context)) { }
    }

    val onShare: () -> Unit = {
        val uri = session.lastSavedUri
        if (uri == null) {
            session.message = resources.getString(R.string.share_failed)
        } else {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, resources.getString(R.string.action_share)))
        }
    }

    val onSave: () -> Unit = {
        val granted = hasLocationPermission(context)
        if (granted || prefs.locationAsked) {
            session.savePhoto(granted) { }
        } else {
            prefs.locationAsked = true
            locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    LaunchedEffect(session.message) {
        val text = session.message ?: return@LaunchedEffect
        val action = if (session.lastSavedUri != null) {
            resources.getString(R.string.action_share)
        } else {
            null
        }
        val result = snackbar.showSnackbar(message = text, actionLabel = action)
        if (result == SnackbarResult.ActionPerformed) onShare()
        session.dismissMessage()
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            PreviewContent(session, lifecycleOwner, simulated, Modifier.fillMaxSize())
            FramingOverlay(Modifier.fillMaxSize())

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                ModeChips(state.mode) { session.setMode(it) }
                Spacer(Modifier.height(10.dp))
                EvBadge(state, session, resources)
                if (session.frozen != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.sim_banner, simulationLabel(state, resources)),
                        color = Accent,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Glass)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            session.cameraError?.let { error ->
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Glass)
                        .padding(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.camera_error, error),
                        color = Bad,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = stringResource(R.string.action_retry),
                        color = Accent,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clickable { session.retryCamera() },
                    )
                }
            }

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            )
        }

        ControlPanel(
            state = state,
            session = session,
            resources = resources,
            simulatedHistogram = simulatedHistogram,
            showHistogram = showHistogram,
            onToggleHistogram = { showHistogram = !showHistogram },
            onFreeze = session::toggleFrozen,
            onSave = onSave,
            onOpenSettings = onOpenSettings,
        )
    }
}

@Composable
private fun PreviewContent(
    session: MeterSession,
    lifecycleOwner: LifecycleOwner?,
    simulated: Bitmap?,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        if (lifecycleOwner != null) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        session.attach(this, lifecycleOwner)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        simulated?.let { image ->
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** Corner brackets and the centre crosshair, like a viewfinder. */
@Composable
private fun FramingOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val inset = 16.dp.toPx()
        val arm = 26.dp.toPx()
        val stroke = 1.6.dp.toPx()
        val color = Color.White.copy(alpha = 0.6f)

        fun bracket(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(color, Offset(x, y), Offset(x + dx * arm, y), stroke, StrokeCap.Square)
            drawLine(color, Offset(x, y), Offset(x, y + dy * arm), stroke, StrokeCap.Square)
        }
        bracket(inset, inset, 1f, 1f)
        bracket(size.width - inset, inset, -1f, 1f)
        bracket(inset, size.height - inset, 1f, -1f)
        bracket(size.width - inset, size.height - inset, -1f, -1f)

        val cx = size.width / 2f
        val cy = size.height / 2f
        val gap = 4.dp.toPx()
        val length = 10.dp.toPx()
        val thin = 1.2.dp.toPx()
        drawLine(color, Offset(cx - gap - length, cy), Offset(cx - gap, cy), thin)
        drawLine(color, Offset(cx + gap, cy), Offset(cx + gap + length, cy), thin)
        drawLine(color, Offset(cx, cy - gap - length), Offset(cx, cy - gap), thin)
        drawLine(color, Offset(cx, cy + gap), Offset(cx, cy + gap + length), thin)
    }
}

@Composable
private fun ModeChips(mode: MeterMode, onSelect: (MeterMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ModeChip(stringResource(R.string.meter_mode_camera), mode == MeterMode.CAMERA) {
            onSelect(MeterMode.CAMERA)
        }
        ModeChip(stringResource(R.string.meter_mode_ambient), mode == MeterMode.AMBIENT) {
            onSelect(MeterMode.AMBIENT)
        }
        ModeChip(stringResource(R.string.meter_mode_manual), mode == MeterMode.MANUAL) {
            onSelect(MeterMode.MANUAL)
        }
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Accent else TextPrimary.copy(alpha = 0.75f),
        fontSize = 11.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) Color(0xCC1C1C22) else Glass)
            .border(1.dp, if (selected) Accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun EvBadge(state: ExposureState, session: MeterSession, resources: Resources) {
    val ev = state.effectiveEv100
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Glass)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = stringResource(R.string.label_ev),
                color = TextMuted,
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = ev?.let { Format.ev(resources, it) } ?: "—",
                color = Accent,
                fontSize = 26.sp,
                fontFamily = FontFamily.Monospace,
            )
            val deviation = state.deviationEv
            if (deviation != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.isBalanced) {
                        stringResource(R.string.deviation_matched)
                    } else {
                        stringResource(
                            R.string.deviation_value,
                            (if (deviation > 0) "+" else "") + Format.ev(resources, deviation),
                        )
                    },
                    color = if (state.isBalanced) Good else Accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        Text(
            text = sourceLabel(session, state.mode),
            color = TextMuted,
            fontSize = 10.sp,
        )
        if (state.outOfRange) {
            Text(
                text = stringResource(R.string.out_of_range),
                color = Bad,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun sourceLabel(session: MeterSession, mode: MeterMode): String = when (mode) {
    MeterMode.MANUAL -> stringResource(R.string.source_manual)
    MeterMode.AMBIENT -> {
        val lux = session.lux
        if (lux == null) {
            stringResource(R.string.source_none)
        } else {
            stringResource(R.string.source_sensor) + " · " +
                stringResource(R.string.lux_value, Format.ev(LocalContext.current.resources, lux.toDouble()))
        }
    }
    MeterMode.CAMERA -> when (session.source) {
        MeterSource.NONE -> stringResource(R.string.source_none)
        MeterSource.AE -> stringResource(R.string.source_ae)
        MeterSource.LUMA -> stringResource(R.string.source_luma)
    }
}

@Composable
private fun ControlPanel(
    state: ExposureState,
    session: MeterSession,
    resources: Resources,
    simulatedHistogram: IntArray?,
    showHistogram: Boolean,
    onToggleHistogram: () -> Unit,
    onFreeze: () -> Unit,
    onSave: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(PanelColor)) {
        if (showHistogram) {
            HistogramView(
                bins = simulatedHistogram ?: session.histogram,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .background(Color(0xFF050507))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            PanelDivider()
        }

        if (state.mode == MeterMode.MANUAL) {
            ManualEvRow(state, session, resources)
            PanelDivider()
        }

        // Colour temperature bar
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val cameraLabel = stringResource(R.string.switch_camera)
            IconButton(
                onClick = session::toggleCamera,
                modifier = Modifier.semantics { contentDescription = cameraLabel },
            ) {
                CameraSwitchGlyph(
                    tint = if (session.frontCamera) Accent else TextMuted.copy(alpha = 0.8f),
                    modifier = Modifier.size(23.dp),
                )
            }
            Text(
                text = Format.cct(resources, session.cct),
                color = TextPrimary,
                fontSize = 19.sp,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            val histogramLabel = stringResource(R.string.histogram_toggle)
            IconButton(
                onClick = onToggleHistogram,
                modifier = Modifier.semantics { contentDescription = histogramLabel },
            ) {
                HistogramGlyph(
                    tint = if (showHistogram) Accent else TextMuted.copy(alpha = 0.75f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        PanelDivider()

        // Column headers with lock toggles
        Row(Modifier.fillMaxWidth().height(42.dp)) {
            HeaderCell(
                label = stringResource(R.string.label_shutter),
                locked = Param.SHUTTER in state.locked,
                description = stringResource(R.string.lock_shutter),
                onClick = { session.selectFree(Param.SHUTTER) },
                modifier = Modifier.weight(1f),
            )
            VerticalRule()
            HeaderCell(
                label = stringResource(R.string.label_aperture),
                locked = Param.APERTURE in state.locked,
                description = stringResource(R.string.lock_aperture),
                onClick = { session.selectFree(Param.APERTURE) },
                modifier = Modifier.weight(1f),
            )
            VerticalRule()
            HeaderCell(
                label = stringResource(R.string.label_iso),
                locked = Param.ISO in state.locked,
                description = stringResource(R.string.lock_iso),
                onClick = { session.selectFree(Param.ISO) },
                modifier = Modifier.weight(1f),
            )
        }
        PanelDivider()

        // Wheels
        Row(Modifier.fillMaxWidth().height(190.dp)) {
            val shutterLabels = remember(resources) {
                Stops.shutters.map { Format.shutterWheel(resources, it) }
            }
            val apertureLabels = remember(resources) {
                Stops.apertures.map { Format.apertureWheel(resources, it) }
            }
            val isoLabels = remember(resources) { Stops.isos.map { it.toString() } }

            WheelPicker(
                labels = shutterLabels,
                selectedIndex = Stops.shutters.indexOf(state.shutter).coerceAtLeast(0),
                onSelected = { session.setShutter(Stops.shutters[it]) },
                animate = state.freeParam == Param.SHUTTER,
                onTouch = { session.touchDrum(Param.SHUTTER) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            VerticalRule()
            WheelPicker(
                labels = apertureLabels,
                selectedIndex = Stops.apertures.indexOf(state.aperture).coerceAtLeast(0),
                onSelected = { session.setAperture(Stops.apertures[it]) },
                animate = state.freeParam == Param.APERTURE,
                onTouch = { session.touchDrum(Param.APERTURE) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            VerticalRule()
            WheelPicker(
                labels = isoLabels,
                selectedIndex = Stops.isos.indexOf(state.iso).coerceAtLeast(0),
                onSelected = { session.setIso(Stops.isos[it]) },
                animate = state.freeParam == Param.ISO,
                onTouch = { session.touchDrum(Param.ISO) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        PanelDivider()

        // Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(58.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val freezeLabel = stringResource(
                if (session.frozen != null) R.string.action_resume else R.string.action_freeze,
            )
            IconButton(
                onClick = onFreeze,
                modifier = Modifier.semantics { contentDescription = freezeLabel },
            ) {
                if (session.frozen != null) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = TextPrimary,
                    )
                } else {
                    PauseGlyph(tint = TextPrimary)
                }
            }
            val saveLabel = stringResource(R.string.action_save)
            IconButton(
                onClick = onSave,
                modifier = Modifier.semantics { contentDescription = saveLabel },
            ) {
                DownloadGlyph(tint = TextPrimary)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.open_settings),
                    tint = TextMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun ManualEvRow(state: ExposureState, session: MeterSession, resources: Resources) {
    Row(
        modifier = Modifier.fillMaxWidth().height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        StepText("−") { session.setManualEv((state.manualEv100 - 0.1).coerceAtLeast(-2.0)) }
        Text(
            text = stringResource(R.string.label_ev) + " " + Format.ev(resources, state.manualEv100),
            color = TextPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 16.sp,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        StepText("+") { session.setManualEv((state.manualEv100 + 0.1).coerceAtMost(20.0)) }
    }
}

@Composable
private fun StepText(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Accent,
        fontSize = 22.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 4.dp),
    )
}

@Composable
private fun HeaderCell(
    label: String,
    locked: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = remember(label) { label.uppercase(Locale.getDefault()) },
            color = if (locked) Accent else TextMuted,
            fontSize = 14.sp,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.Filled.Lock,
            contentDescription = description,
            tint = if (locked) Accent else TextMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun VerticalRule() {
    Box(Modifier.width(1.dp).fillMaxHeight().background(PanelDivider))
}

@Composable
private fun PanelDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(PanelDivider))
}

@Composable
private fun PauseGlyph(tint: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.width(4.dp).height(18.dp).background(tint, RoundedCornerShape(1.dp)))
        Box(Modifier.width(4.dp).height(18.dp).background(tint, RoundedCornerShape(1.dp)))
    }
}

@Composable
private fun DownloadGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.9.dp.toPx()
        val cx = size.width / 2f
        drawLine(tint, Offset(cx, 2.dp.toPx()), Offset(cx, size.height * 0.62f), stroke, StrokeCap.Round)
        drawLine(
            tint,
            Offset(cx - 5.dp.toPx(), size.height * 0.45f),
            Offset(cx, size.height * 0.62f),
            stroke,
            StrokeCap.Round,
        )
        drawLine(
            tint,
            Offset(cx + 5.dp.toPx(), size.height * 0.45f),
            Offset(cx, size.height * 0.62f),
            stroke,
            StrokeCap.Round,
        )
        drawLine(
            tint,
            Offset(3.dp.toPx(), size.height * 0.82f),
            Offset(size.width - 3.dp.toPx(), size.height * 0.82f),
            stroke,
            StrokeCap.Round,
        )
    }
}

@Composable
private fun CameraSwitchGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.5.dp.toPx()
        val w = size.width
        val h = size.height
        val bodyTop = h * 0.44f
        val bodyHeight = h * 0.48f

        // Camera body.
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.05f, bodyTop),
            size = Size(w * 0.72f, bodyHeight),
            cornerRadius = CornerRadius(h * 0.09f, h * 0.09f),
            style = Stroke(stroke),
        )
        // Viewfinder hump, kept on the left so the arrow has room.
        drawLine(tint, Offset(w * 0.18f, bodyTop), Offset(w * 0.24f, h * 0.33f), stroke)
        drawLine(tint, Offset(w * 0.24f, h * 0.33f), Offset(w * 0.42f, h * 0.33f), stroke)
        drawLine(tint, Offset(w * 0.42f, h * 0.33f), Offset(w * 0.48f, bodyTop), stroke)
        // Lens.
        drawCircle(
            color = tint,
            radius = h * 0.13f,
            center = Offset(w * 0.41f, bodyTop + bodyHeight * 0.52f),
            style = Stroke(stroke),
        )
        // Rotation arrow in the top-right corner.
        drawArc(
            color = tint,
            startAngle = 110f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(w * 0.63f, h * 0.04f),
            size = Size(w * 0.30f, h * 0.30f),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        drawLine(
            tint,
            Offset(w * 0.83f, h * 0.10f),
            Offset(w * 0.90f, h * 0.22f),
            stroke,
            StrokeCap.Round,
        )
    }
}

@Composable
private fun HistogramGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val bars = floatArrayOf(0.35f, 0.7f, 0.5f, 0.9f)
        val gap = size.width * 0.12f
        val barWidth = (size.width - gap * (bars.size - 1)) / bars.size
        bars.forEachIndexed { index, height ->
            val left = index * (barWidth + gap)
            drawLine(
                tint,
                Offset(left + barWidth / 2f, size.height),
                Offset(left + barWidth / 2f, size.height * (1f - height)),
                barWidth,
                StrokeCap.Round,
            )
        }
    }
}

private fun simulationLabel(state: ExposureState, resources: Resources): String = listOf(
    Format.aperture(resources, state.aperture),
    Format.shutter(resources, state.shutter),
    Format.iso(resources, state.iso),
).joinToString(" · ")

private fun scaleForSimulation(bitmap: android.graphics.Bitmap): android.graphics.Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= 720) return bitmap
    val ratio = 720f / longest
    return android.graphics.Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * ratio).toInt().coerceAtLeast(1),
        (bitmap.height * ratio).toInt().coerceAtLeast(1),
        true,
    )
}
