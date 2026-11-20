package catatlah.test;

import java.util.Objects;

/** Assertions. Each failure throws AssertionError with a readable message. */
public final class Check {

    private Check() {}

    public static void eq(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public static void eq(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public static void isTrue(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError(what);
        }
    }

    public static void isFalse(boolean condition, String what) {
        if (condition) {
            throw new AssertionError(what);
        }
    }

    public static void notNull(Object value, String what) {
        if (value == null) {
            throw new AssertionError(what + " was null");
        }
    }

    public static void contains(String haystack, String needle) {
        if (haystack == null || !haystack.contains(needle)) {
            throw new AssertionError("expected text to contain <" + needle + "> but was <" + haystack + ">");
        }
    }

    public static void notContains(String haystack, String needle) {
        if (haystack != null && haystack.contains(needle)) {
            throw new AssertionError("expected text NOT to contain <" + needle + "> but was <" + haystack + ">");
        }
    }

    public interface Body {
        void run() throws Exception;
    }

    /** Asserts that the body throws an exception of the given type. */
    public static <T extends Throwable> T fails(Class<T> type, Body body) {
        try {
            body.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                return type.cast(t);
            }
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + t, t);
        }
        throw new AssertionError("expected " + type.getSimpleName() + " but nothing was thrown");
    }
}
