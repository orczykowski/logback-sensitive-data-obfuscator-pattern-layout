package io.github.orczykowski.logback.obfuscator;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class TimeoutRegexCharSequenceTest {

    private static final Pattern SIMPLE_PATTERN = Pattern.compile("hello (\\w+)");

    @Test
    void shouldDelegateCharAtToInnerSequence() {
        var subject = new TimeoutRegexCharSequence("hello", 5000, SIMPLE_PATTERN);

        assertEquals('h', subject.charAt(0));
        assertEquals('e', subject.charAt(1));
        assertEquals('o', subject.charAt(4));
    }

    @Test
    void shouldDelegateLengthToInnerSequence() {
        var subject = new TimeoutRegexCharSequence("hello", 5000, SIMPLE_PATTERN);

        assertEquals(5, subject.length());
    }

    @Test
    void shouldReturnTimeoutRegexCharSequenceFromSubSequence() {
        var subject = new TimeoutRegexCharSequence("hello world", 5000, SIMPLE_PATTERN);

        var sub = subject.subSequence(0, 5);

        assertInstanceOf(TimeoutRegexCharSequence.class, sub);
        assertEquals("hello", sub.toString());
    }

    @Test
    void shouldDelegateToStringToInnerSequence() {
        var subject = new TimeoutRegexCharSequence("hello", 5000, SIMPLE_PATTERN);

        assertEquals("hello", subject.toString());
    }

    @Test
    void shouldWorkWithStringBuilder() {
        var inner = new StringBuilder("test value");
        var subject = new TimeoutRegexCharSequence(inner, 5000, SIMPLE_PATTERN);

        assertEquals('t', subject.charAt(0));
        assertEquals(10, subject.length());
        assertEquals("test value", subject.toString());
    }

    @Test
    void shouldThrowRegexTimeoutExceptionWhenTimeoutExpires() throws InterruptedException {
        var subject = new TimeoutRegexCharSequence("hello", 1, SIMPLE_PATTERN);
        Thread.sleep(10);

        assertThrows(RegexProcessingTimeoutException.class, () -> subject.charAt(0));
    }

    @Test
    void shouldNotThrowWhenWithinTimeout() {
        var subject = new TimeoutRegexCharSequence("hello", 5000, SIMPLE_PATTERN);

        assertDoesNotThrow(() -> subject.charAt(0));
    }

    @Test
    void shouldNotTimeoutForFastRegex() {
        var subject = new TimeoutRegexCharSequence("hello world", 5000, SIMPLE_PATTERN);

        Matcher matcher = SIMPLE_PATTERN.matcher(subject);

        assertTrue(matcher.find());
        assertEquals("world", matcher.group(1));
    }

    @Test
    void shouldIncludePatternInExceptionMessage() throws InterruptedException {
        var pattern = Pattern.compile("test-pattern");
        var subject = new TimeoutRegexCharSequence("hello", 1, pattern);
        Thread.sleep(10);

        var ex = assertThrows(RegexProcessingTimeoutException.class, () -> subject.charAt(0));
        assertTrue(ex.getMessage().contains("test-pattern"));
    }

    @Test
    void shouldNotThrowWhenElapsedTimeEqualsTimeout() {
        var clock = new AtomicLong(0);
        var subject = new TimeoutRegexCharSequence("hello", 10, SIMPLE_PATTERN, clock::get);

        clock.set(TimeUnit.MILLISECONDS.toNanos(10));

        assertDoesNotThrow(() -> subject.charAt(0));
    }

    @Test
    void shouldThrowOneNanosecondAfterTimeout() {
        var clock = new AtomicLong(0);
        var subject = new TimeoutRegexCharSequence("hello", 10, SIMPLE_PATTERN, clock::get);

        clock.set(TimeUnit.MILLISECONDS.toNanos(10) + 1);

        assertThrows(RegexProcessingTimeoutException.class, () -> subject.charAt(0));
    }

    @Test
    void shouldMeasureTimeRelativeToCreationNotToClockOrigin() {
        var start = 1_000_000_000_000L;
        var clock = new AtomicLong(start);
        var subject = new TimeoutRegexCharSequence("hello", 10, SIMPLE_PATTERN, clock::get);

        clock.set(start + TimeUnit.MILLISECONDS.toNanos(9));
        assertDoesNotThrow(() -> subject.charAt(0));

        clock.set(start + TimeUnit.MILLISECONDS.toNanos(11));
        assertThrows(RegexProcessingTimeoutException.class, () -> subject.charAt(0));
    }

    @Test
    void shouldHandleNanoTimeOverflow() {
        var start = Long.MAX_VALUE - TimeUnit.MILLISECONDS.toNanos(5);
        var clock = new AtomicLong(start);
        var subject = new TimeoutRegexCharSequence("hello", 10, SIMPLE_PATTERN, clock::get);

        clock.set(start + TimeUnit.MILLISECONDS.toNanos(8)); // wraps around to negative value
        assertTrue(clock.get() < 0);
        assertDoesNotThrow(() -> subject.charAt(0));

        clock.set(start + TimeUnit.MILLISECONDS.toNanos(11));
        assertThrows(RegexProcessingTimeoutException.class, () -> subject.charAt(0));
    }

    @Test
    void shouldHandleNegativeNanoTimeValues() {
        var start = -5_000_000_000L;
        var clock = new AtomicLong(start);
        var subject = new TimeoutRegexCharSequence("hello", 10, SIMPLE_PATTERN, clock::get);

        clock.set(start + TimeUnit.MILLISECONDS.toNanos(10));
        assertDoesNotThrow(() -> subject.charAt(0));

        clock.set(start + TimeUnit.MILLISECONDS.toNanos(10) + 1);
        assertThrows(RegexProcessingTimeoutException.class, () -> subject.charAt(0));
    }

    @Test
    void shouldShareTimeBudgetWithSubSequence() {
        var clock = new AtomicLong(0);
        var subject = new TimeoutRegexCharSequence("hello world", 10, SIMPLE_PATTERN, clock::get);

        clock.set(TimeUnit.MILLISECONDS.toNanos(6));
        var sub = subject.subSequence(0, 5);
        assertDoesNotThrow(() -> sub.charAt(0));

        clock.set(TimeUnit.MILLISECONDS.toNanos(11));
        assertThrows(RegexProcessingTimeoutException.class, () -> sub.charAt(0));
    }

    @Test
    void shouldNotReadClockOnLengthAndToString() {
        var reads = new AtomicLong(0);
        var subject = new TimeoutRegexCharSequence("hello", 10, SIMPLE_PATTERN, reads::incrementAndGet);
        var readsAfterCreation = reads.get();

        subject.length();
        subject.toString();

        assertEquals(readsAfterCreation, reads.get());
    }

    @Test
    void shouldAbortRegexMatchingWhenClockPassesTimeoutDuringEvaluation() {
        var clock = new AtomicLong(0);
        var step = TimeUnit.MILLISECONDS.toNanos(1);
        var subject = new TimeoutRegexCharSequence("hello world", 5, SIMPLE_PATTERN, () -> clock.getAndAdd(step));

        var matcher = SIMPLE_PATTERN.matcher(subject);

        assertThrows(RegexProcessingTimeoutException.class, matcher::find);
    }

    @Test
    void shouldAbortCatastrophicBacktrackingWithRealClock() {
        var evil = Pattern.compile("(.*a){12}$");
        var input = "a".repeat(30) + "!";
        var subject = new TimeoutRegexCharSequence(input, 50, evil);

        var started = System.nanoTime();
        assertThrows(RegexProcessingTimeoutException.class, () -> evil.matcher(subject).find());
        var elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertTrue(elapsedMillis < 5_000, "regex should be aborted shortly after timeout, took " + elapsedMillis + "ms");
    }
}
