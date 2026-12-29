package toptrumps.web;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Counts how often each key, such as an address, does something. */
@Component
class RateLimiter {

    private static final long FORGET_AFTER_MILLIS = 60_000; //long enough for any allowance to refill

    /** An allowance that refills steadily, so short bursts are fine but not a constant stream. */
    static class Allowance {
        private final double max;
        private final double perNano;
        private double left;
        private long updated = System.nanoTime();

        Allowance(double max, double perSecond) {
            this.max = max;
            this.perNano = perSecond / 1e9;
            this.left = max;
        }

        synchronized boolean take() {
            long now = System.nanoTime();
            left = Math.min(max, left + (now - updated) * perNano);
            updated = now;
            if (left < 1) {
                return false;
            }
            left--;
            return true;
        }

        private synchronized boolean unusedFor(long millis) {
            return System.nanoTime() - updated > millis * 1_000_000;
        }
    }

    private final Map<String, Allowance> allowances = new ConcurrentHashMap<>();

    boolean allow(String key, int perMinute) {
        return allowances.computeIfAbsent(key, k -> new Allowance(perMinute, perMinute / 60.0)).take();
    }

    @Scheduled(fixedDelay = FORGET_AFTER_MILLIS)
    void forgetUnused() {
        allowances.values().removeIf(allowance -> allowance.unusedFor(FORGET_AFTER_MILLIS));
    }
}
