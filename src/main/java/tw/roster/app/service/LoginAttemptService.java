package tw.roster.app.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LoginAttemptService {
    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(10);
    private static final Duration STALE_DURATION = Duration.ofMinutes(30);
    private static final int EVICTION_THRESHOLD = 500;

    private final Map<String, AttemptRecord> attempts = new ConcurrentHashMap<>();

    public void checkAllowed(String key) {
        AttemptRecord record = attempts.get(key);
        if (record == null || record.lockedUntil() == null) {
            return;
        }
        Instant now = Instant.now();
        if (record.lockedUntil().isAfter(now)) {
            long minutes = Math.max(1, Duration.between(now, record.lockedUntil()).toMinutes() + 1);
            throw new IllegalArgumentException("登入失敗次數過多，請於 " + minutes + " 分鐘後再試");
        }
        attempts.remove(key);
    }

    public void recordFailure(String key) {
        Instant now = Instant.now();
        if (attempts.size() >= EVICTION_THRESHOLD) {
            evictStale(now);
        }
        attempts.compute(key, (k, existing) -> {
            boolean expired = existing == null
                    || (existing.lockedUntil() != null && !existing.lockedUntil().isAfter(now))
                    || existing.lastAttemptAt().plus(STALE_DURATION).isBefore(now);
            int count = expired ? 1 : existing.failures() + 1;
            Instant lockUntil = count >= MAX_ATTEMPTS ? now.plus(LOCK_DURATION) : null;
            return new AttemptRecord(count, lockUntil, now);
        });
    }

    public void recordSuccess(String key) {
        attempts.remove(key);
    }

    private void evictStale(Instant now) {
        Instant cutoff = now.minus(STALE_DURATION);
        attempts.entrySet().removeIf(entry -> {
            AttemptRecord rec = entry.getValue();
            boolean lockExpired = rec.lockedUntil() == null || !rec.lockedUntil().isAfter(now);
            return lockExpired && rec.lastAttemptAt().isBefore(cutoff);
        });
    }

    private record AttemptRecord(int failures, Instant lockedUntil, Instant lastAttemptAt) { }
}
