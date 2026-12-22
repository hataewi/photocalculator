# PhotoCalculator

<p align="center">
  <img src="docs/icon.png" width="128" alt="PhotoCalculator icon">
</p>

<p align="center">
  <b>An exposure calculator and light meter for Android, built for photographers who shoot film and digital.</b><br>
  Meter the scene with your phone, pin the parameters you care about, simulate the frame at other settings and save it with the exposure data.
</p>

<p align="center">
  <a href="https://github.com/hataewi/photocalculator/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/hataewi/photocalculator/actions/workflows/ci.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue.svg"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3ddc84.svg">
  <img alt="Languages" src="https://img.shields.io/badge/languages-5-ffc24b.svg">
</p>

---

## What it does

- **Live reflected-light meter.** The camera's own auto-exposure (`SENSOR_EXPOSURE_TIME`, `SENSOR_SENSITIVITY`) is converted to EV<sub>100</sub> in real time, with a frame-brightness fallback on devices that expose no AE result.
- **Incident meter.** The ambient light sensor gives an EV reading in lux-based mode, for the classic incident measurement.
- **Manual mode.** Type the EV yourself when there is nothing to meter.
- **Three parameter wheels.** Shutter, aperture and ISO sit on vertical drums under labelled headers. Exactly two drums hold the values you set, the third is computed from the measured EV: turn the computed drum and it is pinned, while the drum that has not been turned for the longest time starts being computed and spins to the matching value - the way a mechanical exposure calculator works. Tapping a header moves the computed slot there.
- **Front or back camera.** One button above the shutter drum flips the lens; the aperture of the active camera is picked up automatically.
- **Simulated frame.** Freeze a frame, turn the drums, and see the result as if the exposure had been made differently - the histogram is recomputed from the simulated image.
- **Histogram.** 256-bin luminance histogram of the live analysis stream, or of the simulated frame while it is frozen; log-scaled, one tap away in the colour-temperature bar.
- **Colour temperature.** Grey-world estimate of the scene illuminant with McCamy's formula, shown in kelvin.
- **Saving.** Writes a JPEG into `Pictures/PhotoCalculator` with EXIF (`ExposureTime`, `FNumber`, `ISO`, date) and, if you allow it, the GPS position. Optional burned-in settings strip.
- **Five languages.** English by default, with Russian, French, Spanish and German switchable inside the app (and in the system per-app language settings on Android 13+).

## Screenshots

| English | Русский | Français |
|:--:|:--:|:--:|
| <img src="docs/screenshots/en-meter.png" width="240"> | <img src="docs/screenshots/ru-meter.png" width="240"> | <img src="docs/screenshots/fr-meter.png" width="240"> |

| Español | Deutsch | Simulation |
|:--:|:--:|:--:|
| <img src="docs/screenshots/es-meter.png" width="240"> | <img src="docs/screenshots/de-meter.png" width="240"> | <img src="docs/screenshots/en-simulate.png" width="240"> |

| Histogram | Settings | Permissions |
|:--:|:--:|:--:|
| <img src="docs/screenshots/en-histogram.png" width="240"> | <img src="docs/screenshots/en-settings.png" width="240"> | <img src="docs/screenshots/en-permission.png" width="240"> |

The screenshots were taken on the Android emulator, so the "scene" is the emulator's virtual camera.

## Install

**From a release:** download `app-release.apk` (about 3 MB, minified) from [Releases](https://github.com/hataewi/photocalculator/releases) and sideload it. Android 10 (API 29) or newer is required.

**From source:**

```bash
git clone https://github.com/hataewi/photocalculator.git
cd photocalculator
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

You need JDK 17+ and the Android SDK with platform 36 and build-tools 36.0.0 (`local.properties` with `sdk.dir=...` or `ANDROID_HOME`).

## How the metering works

### Exposure value

Everything runs through one quantity - the exposure value at ISO 100:

```
EV100 = log2(N² / t) − log2(ISO / 100)
```

Given a measured EV<sub>100</sub>, the solver returns the parameter that is not pinned:

```
t   = N² · 100 / (ISO · 2^EV100)
N   = √(t · ISO · 2^EV100 / 100)
ISO = 100 · N² / (t · 2^EV100)
```

| Source | Formula | Notes |
|---|---|---|
| Camera AE | `log2(N²/t) − log2(ISO/100)` from `CaptureResult` | Most accurate; uses the phone's real metering |
| Frame brightness | `log2(((Y/255)^2.2)/0.18) + 12 + calibration` | Fallback when no AE result is delivered |
| Ambient sensor | `log2(lux / 2.5) + calibration` | Classic incident measurement |
| Manual | user-supplied EV | For when nothing else applies |

### The drums

Exactly one parameter is computed at a time; the other two keep the values you set.

| You do | What happens |
|---|---|
| Turn the computed drum | it is pinned at the chosen stop; the drum least recently turned becomes computed and spins to the matching value |
| Touch the computed drum | it is pinned at once, before the value changes, and the next drum starts being computed |
| Tap a header | the computed slot moves to that drum |
| Turn a pinned drum | only that value changes; the computed drum follows |
| The computed value leaves the scale | it is clamped to the nearest stop and flagged as out of range |

The deviation is signed the photographer's way: +1 EV means the current settings are one stop **brighter** than the scene, -1 EV one stop darker. Shutter values outside 1/8000 - 30 s are clamped to the ends of the scale.

### Simulated frame

A phone camera cannot physically expose for 30 s at f/1.8 in daylight, so the frozen frame is re-exposed digitally:

```
gain = 2^(deviation · 0.45)
```

The `0.45` gamma keeps the result perceptually close to a real exposure change, and the histogram is recomputed from the scaled image.

### Colour temperature

The mean Y/U/V of the analysis frame is converted to linear RGB, normalised to CIE xy and mapped through McCamy's approximation of the Planckian locus:

```
n = (x − 0.3320) / (0.1858 − y)
CCT = 437n³ + 3601n² + 6861n + 5517
```

Expect roughly ±300 K on a phone sensor - it communicates the cast of the light, it is not a colorimeter.

### Calibration

Phone cameras and ambient light sensors differ by device, so **Settings → Meter calibration** applies a fixed offset of −3…+3 EV to the measured value. Calibrate against a known-good meter or a grey card in daylight.

## Languages

The UI ships in English (default), Russian, French, Spanish and German. Switching happens in **Settings → Language**, which uses AndroidX per-app locales - the choice also appears in the system "App languages" screen on Android 13+.

To add a language: copy `app/src/main/res/values/strings.xml` to `values-<tag>/strings.xml`, translate, and add the tag to `res/xml/locales_config.xml`, `AppPrefs.LANGUAGES`, the picker label map and `resourceConfigurations` in `app/build.gradle.kts`.

Translations are maintained by the authors; native-speaker corrections are very welcome.

## Permissions and privacy

| Permission | Why |
|---|---|
| `CAMERA` | the metering pipeline and the saved frame |
| `ACCESS_FINE_LOCATION` | optional; only for the GPS tag of a saved photo, requested on the first save |
| `ACCESS_COARSE_LOCATION` | optional; on Android 12+ it is what the user grants when choosing "Approximate" in that dialog, and the photo then gets a network-based position |

There is no network code in the app: frames are processed on the device, never uploaded, and no analytics are collected. `allowBackup` is left at the Android default, so nothing leaves the device except the photos you explicitly save.

## Known limitations

- Metering accuracy depends on the device: phone cameras are not calibrated instruments. Use the in-app calibration and, ideally, check against a reference meter.
- On the emulator the virtual camera reports its own AE values, so the readings reflect the virtual scene, not real light.
- The simulated frame is a digital approximation, not a real re-exposure.
- Colour temperature is a grey-world estimate, not a spectrometer reading.
- Portrait orientation only, Android 10+.

## Project layout

```
app/src/main/java/com/hataewi/photocalculator/
├── camera/     CameraX pipeline, AE parsing, ambient light sensor
├── capture/    frame simulation and JPEG/EXIF saving
├── meter/      pure exposure math, state reducer, histogram, colour temperature
├── settings/   preferences
└── ui/         Compose screen, histogram view, settings sheet
```

The `meter/` package has no Android dependencies and is covered by JVM unit tests.

## Development

```bash
./gradlew :app:testDebugUnitTest   # 36 JVM tests: exposure math, solver, histogram, CCT
./gradlew :app:lintDebug           # Android lint, missing translations are errors
./gradlew :app:assembleDebug
```

CI runs the same three commands on every push and pull request.

Release builds are signed with a dedicated key that lives only in the repository secrets (`SIGNING_KEY_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`), so a new release installs over the previous one. Without the secrets the workflow still completes with a debug-signed APK, which cannot be installed over a release build.

## License

[MIT](LICENSE). The app is an independent implementation: no code, assets or text were taken from any commercial app, and the icon is an original AI-generated artwork provided by the project author.

---

## По-русски

**PhotoCalculator** - экспонометр и калькулятор экспозиции для Android.

- Живой замер по камере (реальные значения автоэкспозиции) или по датчику освещённости, плюс ручной ввод EV.
- Три барабана: выдержка, диафрагма и ISO. Два значения фиксированы, третье вычисляется по замеру; крутите вычисляемый - он фиксируется, а свободным становится тот, что дольше всех не трогали.
- Переключение на фронтальную камеру одной кнопкой над выдержкой.
- «Стоп-кадр»: заморозить кадр и посмотреть, как он выглядит при других настройках.
- Гистограмма и цветовая температура в реальном времени.
- Сохранение кадра с параметрами и геопозицией в EXIF.
- Пять языков, переключение в настройках; по умолчанию английский.

Установка: скачайте APK из [релизов](https://github.com/hataewi/photocalculator/releases) или соберите из исходников. Нужен Android 10+. Точность зависит от телефона - в настройках есть коррекция замера ±3 EV.
