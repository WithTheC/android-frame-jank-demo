package dev.fluency.jank;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;

/** A foreground window over main-thread frame callbacks. Start and stop on the main thread. */
public final class FrameJankMonitor {
    public interface Listener {
        /** Called on the main thread. Keep this callback short to avoid affecting the next frame. */
        void onFrame(FrameGapRule.Decision decision, boolean watchdogFired);
    }

    private final FrameGapRule rule;
    private final Listener listener;
    private Window active;

    public FrameJankMonitor(FrameGapRule rule, Listener listener) {
        if (rule == null || listener == null) throw new NullPointerException("rule and listener required");
        this.rule = rule;
        this.listener = listener;
    }

    public void start() {
        requireMainThread();
        if (active != null) return;
        active = new Window();
        active.frames.postFrameCallback(active);
    }

    public void stop() {
        requireMainThread();
        if (active == null) return;
        Window old = active;
        active = null;
        old.frames.removeFrameCallback(old);
        old.finishWatch();
        old.worker.quitSafely();
    }

    private static void requireMainThread() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Call on the main thread");
        }
    }

    // One marker per interval. A delayed runnable already dequeued at cancellation
    // can only affect its own marker, and only before the interval has closed.
    private static final class Watch implements Runnable {
        private boolean closed;
        private boolean fired;

        @Override public synchronized void run() {
            if (!closed) fired = true;
        }

        synchronized boolean close() {
            closed = true;
            return fired;
        }
    }

    private final class Window implements Choreographer.FrameCallback {
        final Choreographer frames = Choreographer.getInstance();
        final HandlerThread worker = new HandlerThread("frame-jank-watchdog");
        final Handler watchdog;
        FrameGapRule.Tick previous;
        Watch pending;

        Window() {
            worker.start();
            watchdog = new Handler(worker.getLooper());
        }

        boolean finishWatch() {
            if (pending == null) return false;
            boolean fired = pending.close();
            watchdog.removeCallbacks(pending);
            pending = null;
            return fired;
        }

        @Override public void doFrame(long vsyncTimeNs) {
            long callbackNs = SystemClock.elapsedRealtimeNanos();
            if (active != this) return;
            FrameGapRule.Tick current = new FrameGapRule.Tick(System.currentTimeMillis(), callbackNs);
            boolean fired = finishWatch();
            FrameGapRule.Decision decision = rule.evaluate(previous, current);
            previous = current;
            pending = new Watch();
            watchdog.postDelayed(pending, rule.minMs);
            frames.postFrameCallback(this);
            listener.onFrame(decision, fired);
        }
    }
}
