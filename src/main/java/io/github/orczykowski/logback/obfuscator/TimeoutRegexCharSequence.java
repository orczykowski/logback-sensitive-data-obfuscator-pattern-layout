package io.github.orczykowski.logback.obfuscator;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * {@link CharSequence} wrapper which aborts regex evaluation once the configured time budget is exceeded.
 * <p>
 * Elapsed time is measured with the monotonic {@link System#nanoTime()} clock, so the timeout is not affected
 * by wall-clock adjustments (NTP sync, manual clock changes, DST etc.).
 */
class TimeoutRegexCharSequence implements CharSequence {

    static final int NO_TIMEOUT = -1;

    private final CharSequence inner;
    private final int timeoutMillis;
    private final Pattern pattern;
    private final LongSupplier nanoClock;
    private final long startNanos;
    private final long timeoutNanos;

    TimeoutRegexCharSequence(final CharSequence inner, final int timeoutMillis, final Pattern pattern) {
        this(inner, timeoutMillis, pattern, System::nanoTime);
    }

    TimeoutRegexCharSequence(final CharSequence inner, final int timeoutMillis, final Pattern pattern, final LongSupplier nanoClock) {
        this(inner, timeoutMillis, pattern, nanoClock, nanoClock.getAsLong());
    }

    private TimeoutRegexCharSequence(final CharSequence inner,
                                     final int timeoutMillis,
                                     final Pattern pattern,
                                     final LongSupplier nanoClock,
                                     final long startNanos) {
        this.inner = inner;
        this.timeoutMillis = timeoutMillis;
        this.pattern = pattern;
        this.nanoClock = nanoClock;
        this.startNanos = startNanos;
        this.timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
    }

    @Override
    public char charAt(final int index) {
        // compare elapsed durations, not absolute timestamps: nanoTime() values may overflow
        if (nanoClock.getAsLong() - startNanos > timeoutNanos) {
            throw new RegexProcessingTimeoutException(timeoutMillis, pattern.pattern());
        }
        return inner.charAt(index);
    }

    @Override
    public int length() {
        return inner.length();
    }

    @Override
    public CharSequence subSequence(final int start, final int end) {
        return new TimeoutRegexCharSequence(inner.subSequence(start, end), timeoutMillis, pattern, nanoClock, startNanos);
    }

    @Override
    public String toString() {
        return inner.toString();
    }
}
