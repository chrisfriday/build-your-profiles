package com.chrisfriday.driverprofiles.profiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** When a change announced by the car is read: at once, and again until the car has gone quiet. Run from app/ by test/run.sh. */
public class EventReadsTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static final long T0 = 5_000;

    static final class Rig {
        final ManualScheduler sched = new ManualScheduler(T0);
        final List<Long> reads = new ArrayList<>();
        final EventReads events = new EventReads(sched, () -> reads.add(sched.now() - T0));
    }

    public static void main(String[] args) throws Exception {
        long A = EventReads.AGAIN_MS;

        Rig one = new Rig();
        one.events.onEvent();
        one.sched.advance(0);
        check(one.reads.equals(Arrays.asList(0L)), "an event is read at once: " + one.reads);
        one.sched.advance(60_000);
        check(one.reads.equals(Arrays.asList(0L, A)), "and once more after it, in case the car's reading was behind its event: " + one.reads);
        check(one.sched.pending() == 0, "then nothing is left waiting");

        // the case that was lost: a second change inside the first one's second
        Rig two = new Rig();
        two.events.onEvent();
        two.sched.advance(400);
        two.events.onEvent();
        two.sched.advance(60_000);
        check(two.reads.equals(Arrays.asList(0L, A, 2 * A)), "a second event within the second is read after it, and once more: " + two.reads);

        // a stream of events is one read a second, not one each
        Rig many = new Rig();
        for (int i = 0; i < 50; i++) { many.events.onEvent(); many.sched.advance(100); }
        many.sched.advance(60_000);
        check(many.reads.size() <= 7, "fifty events in five seconds: " + many.reads.size() + " reads");
        check(many.reads.get(many.reads.size() - 1) >= 4_900, "and the last read is after the last event");

        Rig later = new Rig();
        later.events.onEvent();
        later.sched.advance(10_000);
        later.events.onEvent();
        later.sched.advance(0);
        check(later.reads.equals(Arrays.asList(0L, A, 10_000L)), "an event long after is read at once again: " + later.reads);

        // events come on the car's own threads: together they still start one round
        Rig both = new Rig();
        Thread[] ts = new Thread[8];
        final java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        final Object lock = new Object();
        final int[] posted = {0};
        EventReads shared = new EventReads(new Scheduler() {
            public long now() { return 0; }
            public void after(long d, Runnable r) { synchronized (lock) { posted[0]++; } }
        }, () -> { });
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> { try { go.await(); } catch (InterruptedException e) { return; } shared.onEvent(); });
            ts[i].start();
        }
        go.countDown();
        for (Thread t : ts) t.join();
        check(posted[0] == 2, "eight threads at once: one read now and one after: " + posted[0]);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
