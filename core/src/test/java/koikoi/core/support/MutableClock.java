package koikoi.core.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** 測試用時鐘：固定在某個時間點，可以手動往前推。 */
public class MutableClock extends Clock {
    public static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    private Instant instant;

    public MutableClock(LocalDateTime start) {
        this.instant = start.atZone(TAIPEI).toInstant();
    }

    public void advance(Duration duration) {
        instant = instant.plus(duration);
    }

    public void set(LocalDateTime time) {
        instant = time.atZone(TAIPEI).toInstant();
    }

    public LocalDateTime now() {
        return LocalDateTime.ofInstant(instant, TAIPEI);
    }

    @Override
    public Instant instant() {
        return instant;
    }

    @Override
    public ZoneId getZone() {
        return TAIPEI;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(instant, zone);
    }
}
