package dev.fluency.jank;

/** The adjacent-callback decision from fluency-jank-monitor-v2, before report filtering. */
public final class FrameGapRule {
    public static final long DEFAULT_MIN_MS = 84;
    public static final long MAX_MS = 10_000;
    private static final long NS_PER_MS = 1_000_000;
    public final long minMs;

    public FrameGapRule() { this(DEFAULT_MIN_MS); }

    public FrameGapRule(long minMs) {
        if (minMs < 1 || minMs >= MAX_MS) {
            throw new IllegalArgumentException("minMs must be between 1 and 9999");
        }
        this.minMs = minMs;
    }

    public static final class Tick {
        public final long wallMs;
        /** Actual callback entry, sampled with elapsedRealtimeNanos. Null for legacy input. */
        public final Long callbackNs;

        public Tick(long wallMs, Long callbackNs) {
            this.wallMs = wallMs;
            this.callbackNs = callbackNs;
        }
    }

    public enum Verdict { FIRST_FRAME, AT_OR_BELOW_MIN, JANK, AT_OR_ABOVE_MAX }
    public enum Clock { NONE, CALLBACK_NS, WALL_MS }

    public static final class Decision {
        public final Verdict verdict;
        public final Clock clock;
        /** Signed interval in the units of clock. Zero for FIRST_FRAME. */
        public final long interval;
        public final long startWallMs;
        public final long endWallMs;

        private Decision(Verdict verdict, Clock clock, long interval, long start, long end) {
            this.verdict = verdict;
            this.clock = clock;
            this.interval = interval;
            this.startWallMs = start;
            this.endWallMs = end;
        }
    }

    /** Pass null as previous on the first callback of each observation window. */
    public Decision evaluate(Tick previous, Tick current) {
        if (previous == null || previous.wallMs <= 0) {
            return new Decision(Verdict.FIRST_FRAME, Clock.NONE, 0, current.wallMs, current.wallMs);
        }
        boolean useNs = previous.callbackNs != null && current.callbackNs != null
                && current.callbackNs >= previous.callbackNs;
        long interval = useNs ? current.callbackNs - previous.callbackNs : current.wallMs - previous.wallMs;
        long unitsPerMs = useNs ? NS_PER_MS : 1;
        Verdict verdict;
        if (interval <= minMs * unitsPerMs) {
            verdict = Verdict.AT_OR_BELOW_MIN;
        } else if (interval >= MAX_MS * unitsPerMs) {
            verdict = Verdict.AT_OR_ABOVE_MAX;
        } else {
            verdict = Verdict.JANK;
        }
        long endMs = useNs ? previous.wallMs + interval / NS_PER_MS : current.wallMs;
        return new Decision(verdict, useNs ? Clock.CALLBACK_NS : Clock.WALL_MS,
                interval, previous.wallMs, endMs);
    }
}
