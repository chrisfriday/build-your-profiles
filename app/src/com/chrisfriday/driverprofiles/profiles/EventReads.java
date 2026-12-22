package com.chrisfriday.driverprofiles.profiles;

/**
 * When to read the car after it says something changed. The first event is read at once. The car's own reading can be a little behind its event (a
 * switch-on read as "off" for up to 0.9 s on a real car), and a second change can follow within the second, so it is read again {@link #AGAIN_MS}
 * later, and goes on being read that often until a whole wait has passed with no event. A burst of events is one read a second, never one each.
 *
 * Pure Java. Events may come on any thread; {@code read} runs on the Scheduler's.
 */
public final class EventReads {
    static final long AGAIN_MS = 1_000;

    private final Scheduler scheduler;
    private final Runnable read;
    private boolean waiting;   // a read is still to come
    private boolean more;      // an event came during that wait

    public EventReads(Scheduler scheduler, Runnable read) {
        this.scheduler = scheduler;
        this.read = read;
    }

    /** The car says something changed. */
    public void onEvent() {
        synchronized (this) {
            if (waiting) { more = true; return; }
            waiting = true;
        }
        scheduler.after(0, read);
        scheduler.after(AGAIN_MS, this::again);
    }

    private void again() {
        boolean on;
        synchronized (this) {
            on = more;
            more = false;
            waiting = on;
        }
        if (on) scheduler.after(AGAIN_MS, this::again);
        read.run();
    }
}
