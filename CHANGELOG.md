# Changelog

## Stage 5 – Professional Retouch (0.5.0-stage5)

Added
- **Retouch** tab with 9 brush tools: Skin smoothing, Wrinkle reduction, Acne removal, Blemish removal, Teeth whitening,
  Eye enhancement, Clone stamp, Healing brush and Object eraser. Adjustable brush size and strength.
- Full-image retouch canvas: one finger paints, two fingers pan/zoom (up to 10x), brush cursor, clone source marker.
- **Auto face**: finds upright faces with the Android `FaceDetector` and adds skin smoothing + eye enhancement strokes.
- Non-destructive: strokes are stored in source-image space (`EditParams.retouch`), so they survive rotate / flip / crop,
  appear in undo / redo / reset and are re-applied at full resolution on export.
- Engine: `RetouchMath` (pure; region-based, low memory) and `RetouchEngine`. Skin tools use edge-aware low-pass with a skin-tone
  weight; acne/blemish pick the best-matching clean patch and color-match it; eraser inpaints by multigrid diffusion plus matched grain.
- `Orientation.toOriented / toSource` for mapping between the displayed image and the source image.
- Tests: RetouchMathTest, RetouchDomainTest.

Known limits
- Auto face only detects upright faces (rotate the photo first). Teeth/eye regions are painted manually.
- Eraser is best for small objects; large objects need the generative fill planned for the AI stage.

## Stage 4 – Filters and Effects (0.4.0-stage4)

Added
- **Filters** tab: 19 looks (Cinematic, Teal & Orange, Portrait Soft/Warm, Vintage, Faded Vintage, Film Warm/Cool,
  Black & White x3, Landscape, HDR, Warm, Cool, Matte, Pro Clean/Punch/Moody) with live thumbnails of your photo
  and an Intensity slider. Each look = procedural 3D LUT + optional effects, both scaled by intensity.
- **Effects** tab: Clarity, Texture, Dehaze, Sharpness, Noise reduction, Vignette, Grain.
  Radii scale with image size so preview and full-resolution export match; vignette follows the crop frame.
- `EditParams.effects / filterId / filterIntensity` (non-destructive, in undo/redo/reset/export).
- Engine: `Filters`, `EffectsMath` (box-blur based unsharp masks, edge-aware noise reduction, dark-channel dehaze), second LUT stage in `AdjustmentMath`.
- `AdjustmentEngine.apply(src, params, lut, frame)` is now the single entry point for preview and export.
- Tests: EffectsMathTest, FiltersTest, EffectsTest.

Changed
- Editor tabs are now scrollable (Edit, Adjust, Color, Filters, Effects).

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

## Gallery image compatibility
- Expanded MediaStore gallery discovery to include all image MIME types (including HEIF/HEIC and AVIF where available) instead of only JPEG, PNG, and WebP.
- Added Android ImageDecoder fallback for image providers and formats that BitmapFactory cannot decode, while retaining BitmapFactory downsampling and EXIF handling for supported formats.
