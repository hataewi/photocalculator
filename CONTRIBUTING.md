# Contributing

Thanks for taking a look at PhotoCalculator.

## Getting started

```bash
git clone https://github.com/hataewi/photocalculator.git
cd photocalculator
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Requirements: JDK 17+, Android SDK platform 36 and build-tools 36.0.0. Create
`local.properties` with `sdk.dir=/path/to/Android/Sdk` if `ANDROID_HOME` is not set.

## What belongs where

- `meter/` - pure Kotlin exposure logic. No Android imports; anything added here must be
  unit-testable and covered by a test in `app/src/test`.
- `camera/` - CameraX/Camera2 plumbing. Keep device-specific workarounds behind the
  `CameraController` class.
- `capture/` - saving and simulation. Anything touching MediaStore or EXIF belongs here.
- `ui/` - Compose screens. Strings always go through `strings.xml`, never inline.

## Pull requests

1. One focused change per pull request.
2. Add or update tests for behaviour changes; the CI gate is
   `:app:testDebugUnitTest` plus `:app:lintDebug`.
3. Keep the five translation files in sync - lint fails the build on a missing string.
4. Describe device behaviour in the PR if the change depends on camera hardware; a
   screenshot from a real device helps a lot.

## Translations

Native-speaker corrections are welcome and do not need an issue first. Edit the
`values-<tag>/strings.xml` file and mention the device language in the PR. New languages
also need an entry in `res/xml/locales_config.xml`, `AppPrefs.LANGUAGES`, the language
picker labels and `resourceConfigurations` in `app/build.gradle.kts`.

## Reporting bugs

Include the phone model, Android version, what the meter showed versus what you expected,
and the log lines from `adb logcat | grep -i photocalculator`.
