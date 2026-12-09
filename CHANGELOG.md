# Changelog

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
