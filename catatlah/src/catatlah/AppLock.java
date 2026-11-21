package catatlah;

import java.util.concurrent.locks.ReentrantLock;

/**
 * The one lock every request takes before it touches the ledger.
 *
 * <p>It used to be {@code synchronized (app)}, which held the monitor across the outbound AI call: one
 * slow companion reply blocked every user, including the public cover page. The AI call reads and writes
 * nothing shared — it only sends the snapshot and returns text — so it is run with the lock released and
 * re-taken before the reply is validated and logged. Nothing that touches shared state runs unlocked.
 */
public final class AppLock {

    private static final ReentrantLock LOCK = new ReentrantLock();

    private AppLock() {
    }

    public static void lock() {
        LOCK.lock();
    }

    public static void unlock() {
        LOCK.unlock();
    }

    /** True while the calling thread holds the lock (used by probes and tests). */
    public static boolean heldByCurrentThread() {
        return LOCK.isHeldByCurrentThread();
    }

    /** Runs a call that touches no shared state with the lock released, then takes the lock again. */
    public static <T> T offLock(java.util.function.Supplier<T> call) {
        boolean held = LOCK.isHeldByCurrentThread();
        if (held) {
            LOCK.unlock();
        }
        try {
            return call.get();
        } finally {
            if (held) {
                LOCK.lock();
            }
        }
    }

    /** Same, for the AI call that reports a checked failure (AIServiceException). */
    public static <T> T offLockAi(AiCall<T> call) throws AIServiceException {
        boolean held = LOCK.isHeldByCurrentThread();
        if (held) {
            LOCK.unlock();
        }
        try {
            return call.get();
        } finally {
            if (held) {
                LOCK.lock();
            }
        }
    }

    /** A call that may fail with AIServiceException. */
    public interface AiCall<T> {
        T get() throws AIServiceException;
    }
}
