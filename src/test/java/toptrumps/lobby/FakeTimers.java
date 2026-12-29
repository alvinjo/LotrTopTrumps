package toptrumps.lobby;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** A clock that only moves when told to. */
class FakeTimers implements Timers {

    private record Task(long due, Runnable action) {
    }

    private final List<Task> tasks = new ArrayList<>();
    private long now = 0;

    @Override
    public long nowMillis() {
        return now;
    }

    @Override
    public Timer schedule(Duration delay, Runnable action) {
        Task task = new Task(now + delay.toMillis(), action);
        tasks.add(task);
        return () -> tasks.removeIf(t -> t == task);
    }

    void advance(Duration time) {
        long end = now + time.toMillis();
        while (true) {
            Optional<Task> next = tasks.stream().filter(t -> t.due <= end).min(Comparator.comparingLong(Task::due));
            if (next.isEmpty()) {
                break;
            }
            tasks.remove(next.get());
            now = next.get().due;
            next.get().action.run();
        }
        now = end;
    }

    int waiting() {
        return tasks.size();
    }

    List<Runnable> pending() {
        return tasks.stream().map(Task::action).toList();
    }
}
