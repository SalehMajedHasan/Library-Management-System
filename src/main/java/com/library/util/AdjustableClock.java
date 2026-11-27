package com.library.util;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock whose date can be moved forward, so tests and the demo can simulate late returns. */
public final class AdjustableClock extends Clock {

    private Instant instant;
    private final ZoneId zone;

    public AdjustableClock(LocalDate start) {
        this(start.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
    }

    private AdjustableClock(Instant instant, ZoneId zone) {
        this.instant = instant;
        this.zone = zone;
    }

    public void advanceDays(long days) {
        instant = instant.plus(Duration.ofDays(days));
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return new AdjustableClock(instant, newZone);
    }

    @Override
    public Instant instant() {
        return instant;
    }
}
