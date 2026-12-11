## 0.3.1 - Gallery import compatibility
- Expanded the in-app gallery to include all image MIME types indexed by Android MediaStore, not only JPEG/PNG/WebP.
- Added Android ImageDecoder support (Android 9+) for HEIF/HEIC/AVIF and other OS-supported image formats, with BitmapFactory fallback for Android 8 and provider compatibility.
- Kept EXIF orientation handling for the legacy decoder and retained memory-aware preview downsampling.
- Improved the import error message so the underlying decoding/access problem is visible.

# Changelog

## Stage 3 – Advanced Color Grading (0.3.0-stage3)

Added
- New **Color** tab with five sections:
  - **HSL**: hue / saturation / luminance for 8 color bands (smooth interpolation between band centers, grays untouched).
  - **RGB Curves**: master + R/G/B monotone-cubic curves; drag points, tap to add, double-tap to remove, per-curve reset.
  - **Color Wheels**: shadows / midtones / highlights tint (hue + amount).
  - **Color Balance**: Cyan–Red, Magenta–Green, Yellow–Blue per tonal range.
  - **LUT**: import `.cube` 3D LUTs, 4 built-in looks, intensity slider, trilinear sampling.
- Pipeline order: tone LUT (+curves) -> saturation/vibrance -> HSL -> wheels/balance -> 3D LUT. Same code path for preview and export.
- `EditParams.grade` (non-destructive), included in undo/redo/reset and export.
- Tests: GradingTest (HSL, wheels, balance, curves, LUT, .cube parser), ColorGradeTest.

Changed
- ViewModel uses a generic live-edit mechanism (`updateLive` / `commitLive`) shared by all sliders and gestures.
- Editor panel scrolls (max 320dp in portrait); landscape side panel is 270dp on the Color tab.

Notes
- Imported LUTs live in memory for the current session (project persistence comes later).

## Stage 2 – Professional Adjustments (0.2.0-stage2)

Added
- Adjust tab with Exposure, Brightness, Contrast, Highlights, Shadows, Whites, Blacks, Temperature, Tint, Saturation, Vibrance (-100..100).
- Live preview: sliders render on a 1024px proxy while dragging, then re-render at full preview quality on release (previous renders are cancelled).
- Each slider release is one undo step; tap the value to reset a single slider; Reset restores everything.
- Adjustments stored in `EditParams.adjust` (non-destructive) and applied at export on the cropped result, in row bands to save memory.
- Engine: `AdjustmentMath` (pure, per-channel LUTs + saturation/vibrance pass, parallel rows) and `AdjustmentEngine` (Bitmap wrapper).
- Tests: AdjustmentMathTest, AdjustmentsTest.

Changed
- PhotoCanvas no longer resets zoom when the displayed bitmap changes (only on rotate/flip/crop).
- Landscape side panel widens to 200dp on the Adjust tab.

## Stage 1 – Core Photo Editor (0.1.0-stage1)

Added
- Home screen with recent photos, Gallery (recent photos + album filter, MediaStore) and Android Photo Picker import.
- Editor with large preview, pinch-zoom / pan / double-tap zoom.
- Non-destructive Crop (Free, Original, 1:1, 4:3, 3:4, 16:9, 9:16, 3:2), Rotate L/R, Flip H/V.
- Undo / Redo / Reset (immutable history, 100 steps).
- Export JPEG (quality 50–100) and PNG at original resolution, saved to Pictures/ProfessionalPhotoEditor, with progress.
- Dark Professional theme (charcoal, dark-gray panels, lime accent), portrait + landscape layouts.
- Unit tests: history, edit params, crop math.
- GitHub Actions: tests + assembleDebug, APK uploaded as artifact.

Architecture
- domain/ (pure Kotlin: EditParams, CropRect, HistoryState, CropMath)
- engine/ (ImageLoader, ImageProcessor), data/ (gallery), export/ (ExportEngine), ui/ (Compose + ViewModel)
- Preview uses a 2048px down-sampled bitmap; export decodes the original at full size only once.
