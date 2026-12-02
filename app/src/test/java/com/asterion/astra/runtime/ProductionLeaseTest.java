package com.asterion.astra.runtime;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.*;
import java.io.IOException;

public class ProductionLeaseTest {
    @Test public void actualWorkCannotOverlapAndCancellationRetainsOwnership() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ProductionLease.Ticket first = ProductionLease.acquire("Art","1",()->{})) {
            Future<?> cancelled = worker.submit(()-> {
                try { ProductionLease.acquire("Foundry","cancelled",()->{throw new IOException("cancelled");}); fail(); }
                catch(IOException expected) {} catch(Exception other) { throw new RuntimeException(other); }
            });
            cancelled.get(2,TimeUnit.SECONDS);
            assertEquals("Art",ProductionLease.current().specialist());
            CountDownLatch waiting=new CountDownLatch(1);
            Future<String> next=worker.submit(()->{
                try(ProductionLease.Ticket second=ProductionLease.acquire("Foundry","2",()->waiting.countDown())){
                    return ProductionLease.current().specialist();
                }
            });
            assertTrue(waiting.await(2,TimeUnit.SECONDS));
            assertFalse(next.isDone());
            first.close(); first.close();
            assertEquals("Foundry",next.get(2,TimeUnit.SECONDS));
            assertNull(ProductionLease.current());
        } finally { worker.shutdownNow(); }
    }
}
