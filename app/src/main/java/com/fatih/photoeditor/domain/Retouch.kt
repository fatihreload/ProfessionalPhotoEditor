package com.fatih.photoeditor.domain

enum class RetouchTool(
    val label: String,
    /** default brush size, percent of the image's longer side */
    val defaultPercent: Float,
    val defaultStrength: Float,
    val needsSource: Boolean = false,
    val hint: String,
) {
    SMOOTH("Skin", 5f, 60f, hint = "Paint over skin to smooth it. Eyes, lips and sharp edges are preserved."),
    WRINKLE("Wrinkles", 4f, 50f, hint = "Paint along lines or folds to soften them."),
    ACNE("Acne", 1f, 100f, hint = "Tap or brush over small spots; they are filled from nearby clean skin."),
    BLEMISH("Blemish", 3f, 100f, hint = "Tap a blemish. Size the brush slightly larger than the spot."),
    TEETH("Teeth", 2f, 60f, hint = "Paint over teeth to whiten them. Lips are left alone."),
    EYES("Eyes", 2f, 50f, hint = "Paint over the eyes to add clarity and brightness."),
    CLONE("Clone", 3f, 100f, needsSource = true, hint = "Set a source point, then paint to copy pixels from it."),
    HEAL("Heal", 3f, 100f, needsSource = true, hint = "Like Clone, but matches the color and tone of the target."),
    ERASER("Eraser", 3f, 100f, hint = "Paint over an object to remove it. Works best on small objects."),
}

/** Normalized (0..1) position in the EXIF-corrected *source* image, so it survives rotate/flip/crop. */
data class RetouchPoint(val x: Float, val y: Float)

/**
 * One brush stroke. [radius] is a fraction of the longer image side; [offsetX]/[offsetY] (normalized)
 * are the clone/heal source offset.
 */
data class RetouchOp(
    val tool: RetouchTool,
    val points: List<RetouchPoint>,
    val radius: Float,
    val strength: Float,
    val hardness: Float = 0.5f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

data class Retouch(val ops: List<RetouchOp> = emptyList()) {
    val isNeutral: Boolean get() = ops.isEmpty()
}
