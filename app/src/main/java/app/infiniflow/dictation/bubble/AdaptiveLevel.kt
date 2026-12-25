package app.infiniflow.dictation.bubble

/**
 * Scales the live input level to the range the user is actually speaking in. The floor follows the quietest
 * recent moments and the peak follows the loudest, so quiet voices and loud voices both fill the bars.
 * Both drift back slowly, so the scale adapts to the room within a few seconds.
 */
internal object AdaptiveLevel {
    private var floor = 0f
    private var peak = 0.02f

    /** Called when a new recording starts, so the last one does not set the scale. */
    fun reset() {
        floor = 0f
        peak = 0.02f
    }

    /** Takes a raw level (0 to 1) and returns it scaled to 0 to 1 against the recent range. */
    fun next(raw: Float): Float {
        val x = raw.coerceIn(0f, 1f)
        floor = if (x < floor) x else floor + (x - floor) * 0.003f
        peak = if (x > peak) x else peak - (peak - x) * 0.004f
        val span = (peak - floor).coerceAtLeast(0.02f)
        return ((x - floor) / span).coerceIn(0f, 1f)
    }
}
