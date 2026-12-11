package com.hataewi.photocalculator.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.hataewi.photocalculator.R
import com.hataewi.photocalculator.capture.FrameSimulator
import com.hataewi.photocalculator.meter.MeterMode
import com.hataewi.photocalculator.meter.Param
import com.hataewi.photocalculator.settings.AppPrefs
import com.hataewi.photocalculator.ui.theme.Accent
import com.hataewi.photocalculator.ui.theme.Background
import com.hataewi.photocalculator.ui.theme.Good
import com.hataewi.photocalculator.ui.theme.Outline
import com.hataewi.photocalculator.ui.theme.SurfaceDark
import com.hataewi.photocalculator.ui.theme.SurfaceElevated
import com.hataewi.photocalculator.ui.theme.TextMuted
import com.hataewi.photocalculator.ui.theme.TextPrimary
import kotlin.math.abs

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

    LaunchedEffect(session.message) {
        session.message?.let {
            snackbar.showSnackbar(it)
            session.dismissMessage()
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        session.savePhoto(granted) { }
    }

    val onSave: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted || prefs.locationAsked) {
            session.savePhoto(granted) { }
        } else {
            prefs.locationAsked = true
            locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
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

    Scaffold(
        containerColor = Background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Header(onOpenSettings)
            EvBlock(state, session)
            ModeChips(state.mode) { session.setMode(it) }
            Spacer(Modifier.height(10.dp))
            PreviewArea(
                modifier = Modifier.weight(1f),
                session = session,
                lifecycleOwner = lifecycleOwner,
                state = state,
            )
            Spacer(Modifier.height(6.dp))
            Parameters(state, session)
            Spacer(Modifier.height(6.dp))
            Actions(
                frozen = session.frozen != null,
                onFreeze = session::toggleFrozen,
                onSave = onSave,
                onShare = onShare,
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            color = TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onOpenSettings) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = stringResource(R.string.open_settings),
                tint = TextMuted,
            )
        }
    }
}

@Composable
private fun EvBlock(state: com.hataewi.photocalculator.meter.ExposureState, session: MeterSession) {
    val resources = LocalContext.current.resources
    val ev = state.effectiveEv100
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.label_ev),
                color = TextMuted,
                fontSize = 11.sp,
                letterSpacing = 3.sp,
            )
            Text(
                text = ev?.let { Format.ev(resources, it) } ?: "—",
                color = Accent,
                fontSize = 42.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 44.sp,
            )
            Text(
                text = sourceLabel(session, state.mode),
                color = TextMuted,
                fontSize = 11.sp,
            )
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 4.dp)) {
            val deviation = state.deviationEv
            val balanced = state.isBalanced
            val label = when {
                deviation == null -> ""
                balanced -> stringResource(R.string.deviation_matched)
                else -> stringResource(
                    R.string.deviation_value,
                    (if (deviation > 0) "+" else "") + Format.ev(resources, deviation),
                )
            }
            Text(
                text = label,
                color = if (balanced) Good else Accent,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
            )
            if (state.outOfRange) {
                Text(
                    text = stringResource(R.string.out_of_range),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 11.sp,
                )
            }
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
    MeterMode.CAMERA -> when {
        session.reading == null -> stringResource(R.string.source_none)
        session.reading?.fromAe == true -> stringResource(R.string.source_ae)
        else -> stringResource(R.string.source_luma)
    }
}

@Composable
private fun ModeChips(mode: MeterMode, onSelect: (MeterMode) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ModeChip(stringResource(R.string.meter_mode_camera), mode == MeterMode.CAMERA, Modifier.weight(1f)) {
            onSelect(MeterMode.CAMERA)
        }
        ModeChip(stringResource(R.string.meter_mode_ambient), mode == MeterMode.AMBIENT, Modifier.weight(1f)) {
            onSelect(MeterMode.AMBIENT)
        }
        ModeChip(stringResource(R.string.meter_mode_manual), mode == MeterMode.MANUAL, Modifier.weight(1f)) {
            onSelect(MeterMode.MANUAL)
        }
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Accent.copy(alpha = 0.18f) else SurfaceDark)
            .border(1.dp, if (selected) Accent else Outline, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) Accent else TextMuted,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun PreviewArea(
    modifier: Modifier,
    session: MeterSession,
    lifecycleOwner: LifecycleOwner?,
    state: com.hataewi.photocalculator.meter.ExposureState,
) {
    val resources = LocalContext.current.resources
    val frozen = session.frozen
    val previewSource = remember(frozen) { frozen?.bitmap?.let { scaleForSimulation(it) } }
    val deviation = state.deviationEv ?: 0.0
    val simulated = remember(previewSource, deviation) {
        previewSource?.let { FrameSimulator.apply(it, deviation) }
    }
    val bins = remember(simulated, session.histogram) {
        simulated?.let { FrameSimulator.histogram(it, step = 4) } ?: session.histogram
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceDark),
    ) {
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
            androidx.compose.foundation.Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }

        // Centre spot
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.11f
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = radius,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f),
            )
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = androidx.compose.ui.geometry.Offset(size.width / 2 - radius * 0.35f, size.height / 2),
                end = androidx.compose.ui.geometry.Offset(size.width / 2 + radius * 0.35f, size.height / 2),
                strokeWidth = 2f,
            )
        }

        // Colour temperature
        Text(
            text = Format.cct(resources, session.cct),
            color = TextPrimary,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x99000000))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )

        if (frozen != null) {
            val settings = listOf(
                Format.aperture(resources, state.aperture),
                Format.shutter(resources, state.shutter),
                Format.iso(resources, state.iso),
            ).joinToString(" · ")
            Text(
                text = stringResource(R.string.sim_banner, settings),
                color = Accent,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        if (state.mode == MeterMode.MANUAL) {
            Column(
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.8f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.label_ev) + " " + Format.ev(resources, state.manualEv100),
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 18.sp,
                )
                Slider(
                    value = state.manualEv100.toFloat(),
                    onValueChange = { session.setManualEv(it.toDouble()) },
                    valueRange = -2f..20f,
                )
            }
        }

        if (bins.isNotEmpty()) {
            HistogramView(
                bins = bins,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .fillMaxWidth(0.62f)
                    .height(56.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }

        session.cameraError?.let { error ->
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xCC000000))
                    .padding(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.camera_error, error),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = session::retryCamera) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}

@Composable
private fun Parameters(
    state: com.hataewi.photocalculator.meter.ExposureState,
    session: MeterSession,
) {
    val resources = LocalContext.current.resources
    Column {
        ParameterRow(
            label = stringResource(R.string.label_aperture),
            value = Format.aperture(resources, state.aperture),
            locked = Param.APERTURE in state.locked,
            lockDescription = stringResource(R.string.lock_aperture),
            onStepDown = { session.step(Param.APERTURE, false) },
            onStepUp = { session.step(Param.APERTURE, true) },
            onToggleLock = { session.toggleLock(Param.APERTURE) },
        )
        ParameterRow(
            label = stringResource(R.string.label_shutter),
            value = Format.shutter(resources, state.shutter),
            locked = Param.SHUTTER in state.locked,
            lockDescription = stringResource(R.string.lock_shutter),
            onStepDown = { session.step(Param.SHUTTER, false) },
            onStepUp = { session.step(Param.SHUTTER, true) },
            onToggleLock = { session.toggleLock(Param.SHUTTER) },
        )
        ParameterRow(
            label = stringResource(R.string.label_iso),
            value = Format.iso(resources, state.iso),
            locked = Param.ISO in state.locked,
            lockDescription = stringResource(R.string.lock_iso),
            onStepDown = { session.step(Param.ISO, false) },
            onStepUp = { session.step(Param.ISO, true) },
            onToggleLock = { session.toggleLock(Param.ISO) },
        )
    }
}

@Composable
private fun ParameterRow(
    label: String,
    value: String,
    locked: Boolean,
    lockDescription: String,
    onStepDown: () -> Unit,
    onStepUp: () -> Unit,
    onToggleLock: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = TextMuted,
            fontSize = 13.sp,
            modifier = Modifier.width(96.dp),
        )
        StepButton(text = "−", description = stringResource(R.string.step_down), onClick = onStepDown)
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 19.sp,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        StepButton(text = "+", description = stringResource(R.string.step_up), onClick = onStepUp)
        IconButton(onClick = onToggleLock, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = lockDescription,
                tint = if (locked) Accent else TextMuted.copy(alpha = 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun StepButton(text: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = TextPrimary, fontSize = 22.sp)
    }
}

@Composable
private fun Actions(
    frozen: Boolean,
    onFreeze: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = onFreeze, modifier = Modifier.weight(1f)) {
            Text(stringResource(if (frozen) R.string.action_resume else R.string.action_freeze))
        }
        Button(onClick = onSave, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.action_save))
        }
        IconButton(onClick = onShare) {
            Icon(
                Icons.Filled.Share,
                contentDescription = stringResource(R.string.action_share),
                tint = TextMuted,
            )
        }
    }
}

private fun scaleForSimulation(bitmap: android.graphics.Bitmap): android.graphics.Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= 900) return bitmap
    val ratio = 900f / longest
    return android.graphics.Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * ratio).toInt().coerceAtLeast(1),
        (bitmap.height * ratio).toInt().coerceAtLeast(1),
        true,
    )
}
