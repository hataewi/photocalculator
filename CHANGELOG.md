# Changelog

All notable changes to this project are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and the project adheres to [Semantic Versioning](https://semver.org/).

## [0.2.0] - 2026-12-11

### Changed

- Redesigned the metering screen around the camera: full-bleed preview with viewfinder
  brackets and a centre crosshair, a dark control panel with the colour temperature,
  three labelled wheels (shutter, aperture, ISO) and a compact action bar.
- Lock toggles moved into the wheel headers; turning a wheel pins its value.
- Exposure parameters now follow a smoothed measurement with a 0.2 EV dead band, so the
  wheels do not jitter while the meter is running.
- Histogram moved behind a toggle in the colour-temperature bar.

## [0.1.0] - 2026-12-11

### Added

- Live reflected-light meter driven by the camera's own auto-exposure values, with a
  frame-brightness fallback for devices that report none.
- Incident metering through the ambient light sensor and a manual EV mode.
- Aperture / shutter / ISO locks with a solver that keeps pinned values across meter
  updates and walks ISO when the shutter leaves the physical range.
- Frozen-frame simulation of other exposure settings, with a recomputed histogram.
- Real-time luminance histogram and colour-temperature estimate (McCamy).
- Saving to `Pictures/PhotoCalculator` with EXIF exposure data, optional GPS and an
  optional burned-in settings strip.
- Five languages (English, Russian, French, Spanish, German) with an in-app switcher
  built on AndroidX per-app locales.
- 32 JVM unit tests for the exposure math, the solver, the histogram and colour
  temperature; lint configuration treats missing translations as errors.
- GitHub Actions CI (tests, lint, debug APK) and a tag-driven release workflow.

[0.1.0]: https://github.com/hataewi/photocalculator/releases/tag/v0.1.0

[0.2.0]: https://github.com/hataewi/photocalculator/releases/tag/v0.2.0
