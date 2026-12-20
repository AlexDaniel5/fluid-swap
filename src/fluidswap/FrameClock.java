package fluidswap;

import java.util.concurrent.locks.LockSupport;

/**
 * The game loop's pacing: when the next fixed step is due, how many steps
 * a wake should run, and a sleep that lands close to a deadline without
 * waking the CPU any more often than it must.
 *
 * <p>Steps fall on a fixed schedule ({@code start + k * step}); a wake runs
 * every step whose time has come, so the game keeps real-time speed however
 * late a wake is. A long stall (a window drag, a GC) runs at most
 * {@code maxSteps} and drops the rest rather than replaying them at once.
 */
final class FrameClock {

    private final long stepNanos;
    private final int maxSteps;
    private long next = Long.MIN_VALUE; // when the next step is due

    // How much earlier than a deadline the sleep hands over to yielding:
    // learnt from how late parkNanos has woken (about 0.1 ms on most systems,
    // up to a timer tick, 1-16 ms, on some).
    private long margin = 1_000_000;

    FrameClock(double stepSeconds, int maxSteps) {
        this.stepNanos = Math.round(stepSeconds * 1e9);
        this.maxSteps = maxSteps;
    }

    /**
     * Called on waking at {@code now}: the number of steps to run. The first
     * call only starts the schedule (no steps).
     */
    int stepsDue(long now) {
        if (next == Long.MIN_VALUE) {
            next = now + stepNanos;
            return 0;
        }
        int n = 0;
        while (now - next >= 0 && n < maxSteps) {
            next += stepNanos;
            n++;
        }
        if (now - next >= 0) next = now + stepNanos; // a long stall: drop the rest
        return n;
    }

    /** When the next step is due (System.nanoTime() time). */
    long nextDue() {
        return next;
    }

    /** Sleep until the next step is due. */
    void sleepUntilDue() throws InterruptedException {
        sleepUntil(next);
    }

    /**
     * Sleep until {@code deadline}: park for most of the wait, then yield
     * for the last stretch, which the OS timer can't be trusted to hit.
     */
    void sleepUntil(long deadline) throws InterruptedException {
        while (true) {
            long left = deadline - System.nanoTime();
            if (left <= 0) return;
            if (Thread.interrupted()) throw new InterruptedException();
            if (left > margin) {
                long ask = left - margin;
                long before = System.nanoTime();
                LockSupport.parkNanos(ask);
                long late = System.nanoTime() - before - ask;
                // Learn the timer's lateness: jump up to a late wake, ease back down.
                margin = Math.min(20_000_000, Math.max(200_000, late > margin ? late + 200_000 : (margin * 15 + late) / 16));
            } else {
                Thread.yield();
            }
        }
    }

    /** The current yield stretch, in nanoseconds (for tests). */
    long margin() {
        return margin;
    }
}
