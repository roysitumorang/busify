package com.roysitumorang.busify.helper;

import java.time.Instant;

/** Times are stored as bigint: nanoseconds since 1970 in UTC. */
public final class NanoTime {
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private NanoTime() {
    }

    public static long toNanos(Instant time) {
        return Math.addExact(Math.multiplyExact(time.getEpochSecond(), NANOS_PER_SECOND), time.getNano());
    }

    public static Instant fromNanos(long nanos) {
        return Instant.ofEpochSecond(Math.floorDiv(nanos, NANOS_PER_SECOND), Math.floorMod(nanos, NANOS_PER_SECOND));
    }
}
