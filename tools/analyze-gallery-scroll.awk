# Aggregate PERF metric=scroll_jank records and enforce the M1 gallery acceptance gate.
# Samples are grouped by explicit pass markers so warm-up/stale samples cannot count.
# Each recorded pass must produce frame metrics for a library of the required size.

BEGIN {
    if (minimum_media_items <= 0) minimum_media_items = 1000
    if (minimum_passes <= 0) minimum_passes = 3
    current_pass = 0
}

/^AURA_BENCHMARK_PASS pass=/ {
    for (i = 1; i <= NF; i++) {
        split($i, field, "=")
        if (field[1] == "pass") current_pass = field[2] + 0
    }
    if (current_pass > highest_pass) highest_pass = current_pass
    next
}

/PERF metric=scroll_jank/ && current_pass > 0 {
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
        pass_samples[current_pass]++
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
        print "FAIL: no scroll frame metrics were recorded in the measured passes. Check that the Library grid was visible and scrollable."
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
    if (highest_pass < minimum_passes) {
        printf "FAIL: only %d measurement passes were recorded; at least %d are required.\n", highest_pass, minimum_passes
        exit 5
    }
    for (pass = 1; pass <= minimum_passes; pass++) {
        if (pass_samples[pass] == 0) {
            printf "FAIL: measurement pass %d contains no scroll frame metrics.\n", pass
            exit 6
        }
    }
    printf "Measurement passes: %d (all contain frame samples)\n", minimum_passes
    percent = total_within_16ms * 100.0 / total_frames
    printf "Frames: %d | Within 16 ms: %d (%.1f%%)\n", total_frames, total_within_16ms, percent
    if (percent < 95.0) {
        print "FAIL: M1 target is at least 95% of sampled frames within 16 ms."
        exit 1
    }
    print "PASS: M1 scroll-frame target met across the required warmed measurement passes. Repeat on the required physical-device/API matrix before closing M1."
}
