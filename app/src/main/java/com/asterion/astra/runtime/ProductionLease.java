package com.asterion.astra.runtime;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Device-local admission for memory-intensive native inference and production.
 * No persistent lock, no new service, no forced coupling of specialist content.
 */
public final class ProductionLease {
    @FunctionalInterface public interface Check { void check() throws Exception; }
    public record Owner(String specialist, String jobId) {}
    private static final Semaphore permit = new Semaphore(1, true);
    private static final AtomicReference<Owner> owner = new AtomicReference<>();

    public static Owner current() { return owner.get(); }

    public static Ticket acquire(String specialist, String id, Check signal) throws Exception {
        if (specialist == null || specialist.isBlank() || id == null || id.isBlank())
            throw new IllegalArgumentException("Invalid production identity");
        for (;;) {
            signal.check();
            if (!permit.tryAcquire(200, TimeUnit.MILLISECONDS)) continue;
            try {
                signal.check();
                Owner held = new Owner(specialist, id);
                if (!owner.compareAndSet(null, held)) throw new IllegalStateException("Production lease invariant");
                return new Ticket(held);
            } catch (Exception | Error failure) {
                permit.release();
                throw failure;
            }
        }
    }

    public static final class Ticket implements AutoCloseable {
        private final Owner held;
        private final AtomicBoolean released = new AtomicBoolean();
        private Ticket(Owner held) { this.held = held; }
        @Override public void close() {
            if (!released.compareAndSet(false,true)) return;
            if (!owner.compareAndSet(held,null))
                throw new IllegalStateException("Production lease owner changed");
            permit.release();
        }
    }
    private ProductionLease() {}
}
