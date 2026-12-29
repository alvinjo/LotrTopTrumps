package toptrumps.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import toptrumps.lobby.LobbyService;
import toptrumps.lobby.Timers;

import java.time.Duration;

/** Shows whether the site is working, for an uptime checker, and logs how busy it is. */
@RestController
class Monitor {

    private static final Logger LOG = LoggerFactory.getLogger(Monitor.class);
    private static final Duration BEAT = Duration.ofSeconds(10);
    private static final long STUCK_AFTER_MILLIS = 60_000;

    private final LobbyService lobbies;
    private final LobbySocketHandler sockets;
    private final Timers timers;
    private volatile long lastBeat;
    private boolean wasBusy = false;

    Monitor(LobbyService lobbies, LobbySocketHandler sockets, Timers timers) {
        this.lobbies = lobbies;
        this.sockets = sockets;
        this.timers = timers;
        beat();
    }

    /** Games stop if the timers do, even though pages would still load. */
    private void beat() {
        lastBeat = timers.nowMillis();
        timers.schedule(BEAT, this::beat);
    }

    @GetMapping("/api/health")
    ResponseEntity<String> health() {
        boolean working = timers.nowMillis() - lastBeat < STUCK_AFTER_MILLIS;
        return working ? ResponseEntity.ok("ok") : ResponseEntity.status(503).body("timers have stopped");
    }

    @Scheduled(fixedRate = 300_000)
    void logActivity() {
        int open = lobbies.count();
        if (open > 0 || wasBusy) {
            Runtime memory = Runtime.getRuntime();
            LOG.info("{} lobbies, {} games, {} connections, {} MB used of {} MB", open, lobbies.playing(),
                    sockets.count(), (memory.totalMemory() - memory.freeMemory()) >> 20, memory.maxMemory() >> 20);
        }
        wasBusy = open > 0;
    }
}
