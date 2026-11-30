# Aggregate PERF metric=scroll_jank records and enforce the M1 gallery acceptance gate.
# Inputs are timestamped logcat lines; each metric record must include its active media count.

BEGIN {
    if (minimum_media_items <= 0) minimum_media_items = 1000
}

/PERF metric=scroll_jank/ {
    frames = 0
    within_16ms = 0
    media_items = 0
    for (i = 1; i <= NF; i++) {
        split($i, field, "=")
        if (field[1] == "frame_count") frames = field[2] + 0
        if (field[1] == "within_16ms") within_16ms = field[2] + 0
        if (field[1] == "media_items") media_items = field[2] + 0
    }
    if (frames > 0) {
        samples++
        total_frames += frames
        total_within_16ms += within_16ms
        if (media_items <= 0) missing_media_count = 1
        else if (minimum_observed_items == 0 || media_items < minimum_observed_items) {
            minimum_observed_items = media_items
        }
    }
}

END {
    if (samples == 0 || total_frames == 0) {
        print "FAIL: no scroll frame metrics were recorded. Check that the Library grid was visible and scrollable."
        exit 2
    }
    if (missing_media_count || minimum_observed_items == 0) {
        print "FAIL: scroll metrics did not include a valid media_items count. Update/reinstall the instrumented Aura build."
        exit 3
    }
    printf "Samples: %d | Minimum grid items: %d | Required: %d\n", samples, minimum_observed_items, minimum_media_items
    if (minimum_observed_items < minimum_media_items) {
        print "FAIL: the active Library grid is below the required media count. Select All media or add more indexed items."
        exit 4
    }
    percent = total_within_16ms * 100.0 / total_frames
    printf "Frames: %d | Within 16 ms: %d (%.1f%%)\n", total_frames, total_within_16ms, percent
    if (percent < 95.0) {
        print "FAIL: M1 target is at least 95% of sampled frames within 16 ms."
        exit 1
    }
    print "PASS: M1 scroll-frame target met for this run. Repeat on the required device/API matrix before closing M1."
}
