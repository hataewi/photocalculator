# Changelog

All notable changes to this project are documented in this file.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and the project adheres to [Semantic Versioning](https://semver.org/).

## [0.3.2] - 2026-12-22

### Fixed

- The "Out of range" warning now appears and clears as soon as the required
  exposure crosses the end of the scale, even when the computed drum stays on the
  same end stop.
- The frozen-frame histogram is again recomputed from the simulated exposure
  instead of showing the live camera stream.
- Granting only approximate location (the "Approximate" choice in the Android 12+
  permission dialog) is now honoured: the photo gets a network-based position
  instead of being saved without one.
- Leaving the screen while a photo was still waiting for a location fix could
  reject the background save task and crash the app; the save now finishes
  quietly.
- The changelog no longer links to a 0.1.0 release that was never published.

### Changed

- Removed unused helpers left over from earlier versions.

## [0.3.1] - 2026-12-11

### Changed

- Release builds are minified and resource-shrunk: the APK went from 20 MB to
  about 3 MB, with startup profiles kept for a fast cold start.
- Release APKs are now signed with a dedicated key kept in the repository
  secrets, so a new release installs over the previous one instead of asking for
  an uninstall.

### Fixed

- Saved photos now record the pixel dimensions in EXIF and write the ISO through
  the EXIF 2.3 name, so viewers no longer show a 0x0 image or a missing ISO.

## [0.3.0] - 2026-12-11

### Added

- A camera-switch button above the shutter drum flips between the back and the
  front camera; a device without a usable selfie camera falls back automatically.

### Changed

- New launcher icon: a circular exposure gauge over a camera.
- The reset action was removed; the base ISO setting now only defines the ISO the
  app starts with.
- The wheels now behave like a mechanical exposure calculator: exactly two drums
  hold the values you set and the third is computed from the measured EV. Turning
  the computed drum fixes it and hands the free slot to the drum that has not been
  turned for the longest time, which then spins to the matching value.
- A single touch on a computed drum fixes it immediately, before the value changes.
- Tapping a drum header moves the free slot there directly.
- The computed drum only moves when the solved stop changes, so it tracks the
  meter without jitter between neighbouring values.
- Column headers are larger (14sp) and still fit every translated label.
- Switching between reflected, incident and manual no longer rearranges the
  drums: the mode only changes where the measurement comes from.
- The launcher label wraps between the two words instead of splitting the
  last letter onto its own line.

### Fixed

- A drum could flip between locked and computed on its own when the exposure
  jumped sharply: the wheel is now only read after a real drag finishes, so the
  computed drum spinning to a new value can never look like a selection.
- A photo saved with the geotag option could end up without a position when the
  phone had no cached fix; the app now requests a single fresh location with a
  four-second timeout before writing EXIF.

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

[0.2.0]: https://github.com/hataewi/photocalculator/releases/tag/v0.2.0
[0.3.0]: https://github.com/hataewi/photocalculator/releases/tag/v0.3.0
[0.3.1]: https://github.com/hataewi/photocalculator/releases/tag/v0.3.1
[0.3.2]: https://github.com/hataewi/photocalculator/releases/tag/v0.3.2
