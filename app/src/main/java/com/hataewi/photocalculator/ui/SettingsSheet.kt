package com.hataewi.photocalculator.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.os.LocaleListCompat
import com.hataewi.photocalculator.R
import com.hataewi.photocalculator.meter.Stops
import com.hataewi.photocalculator.settings.AppPrefs
import com.hataewi.photocalculator.ui.theme.Accent
import com.hataewi.photocalculator.ui.theme.Outline
import com.hataewi.photocalculator.ui.theme.SurfaceDark
import com.hataewi.photocalculator.ui.theme.TextMuted
import com.hataewi.photocalculator.ui.theme.TextPrimary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    prefs: AppPrefs,
    onPrefsChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var calibration by remember { mutableStateOf(prefs.calibrationEv) }
    var baseIso by remember { mutableStateOf(prefs.baseIso) }
    var stamp by remember { mutableStateOf(prefs.stampSettings) }
    val locale = LocalConfiguration.current.locales[0]
    val calibrationLabel = remember(calibration, locale) {
        val format = java.text.NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
        val sign = when {
            calibration > 0.05f -> "+"
            calibration < -0.05f -> "\u2212"
            else -> ""
        }
        sign + format.format(abs(calibration))
    }
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceDark,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_title),
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.settings_close), tint = TextMuted)
                }
            }

            Spacer(Modifier.height(8.dp))
            SectionTitle(stringResource(R.string.settings_language))
            AppPrefs.LANGUAGES.forEach { code ->
                LanguageRow(
                    label = stringResource(languageLabel(code)),
                    selected = prefs.language == code,
                    onClick = {
                        prefs.language = code
                        val locales = if (code == AppPrefs.SYSTEM_LANGUAGE) {
                            LocaleListCompat.getEmptyLocaleList()
                        } else {
                            LocaleListCompat.forLanguageTags(code)
                        }
                        AppCompatDelegate.setApplicationLocales(locales)
                        onDismiss()
                    },
                )
            }

            HorizontalDivider(color = Outline, modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_calibration))
            Text(
                text = stringResource(
                    R.string.settings_calibration_summary,
                    calibrationLabel,
                ),
                color = Accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
            )
            Slider(
                value = calibration,
                onValueChange = {
                    calibration = (it * 10f).roundToInt() / 10f
                    prefs.calibrationEv = calibration
                    onPrefsChanged()
                },
                valueRange = -3f..3f,
                steps = 59,
            )
            Text(
                text = stringResource(R.string.settings_calibration_hint),
                color = TextMuted,
                fontSize = 12.sp,
            )
            TextButton(
                onClick = {
                    calibration = 0f
                    prefs.calibrationEv = 0f
                    onPrefsChanged()
                },
            ) {
                Text(stringResource(R.string.settings_reset))
            }

            HorizontalDivider(color = Outline, modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_base_iso))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(100, 200, 400, 800, 1600, 3200).forEach { iso ->
                    IsoChip(
                        iso = iso,
                        selected = baseIso == iso,
                        onClick = {
                            baseIso = iso
                            prefs.baseIso = iso
                            onPrefsChanged()
                        },
                    )
                }
            }
            Text(
                text = stringResource(R.string.settings_base_iso_hint),
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )

            HorizontalDivider(color = Outline, modifier = Modifier.padding(vertical = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_stamp),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = stamp,
                    onCheckedChange = {
                        stamp = it
                        prefs.stampSettings = it
                    },
                )
            }

            HorizontalDivider(color = Outline, modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_about))
            Text(
                text = stringResource(R.string.settings_version, version.ifEmpty { "0.1.0" }),
                color = TextMuted,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = TextMuted,
        fontSize = 12.sp,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun LanguageRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            color = if (selected) Accent else TextPrimary,
            fontSize = 15.sp,
        )
    }
}

private fun languageLabel(code: String): Int = when (code) {
    AppPrefs.SYSTEM_LANGUAGE -> R.string.language_system
    "en" -> R.string.language_en
    "ru" -> R.string.language_ru
    "fr" -> R.string.language_fr
    "es" -> R.string.language_es
    else -> R.string.language_de
}

@Composable
private fun IsoChip(iso: Int, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = iso.toString(),
        color = if (selected) Accent else TextMuted,
        fontSize = 13.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}
