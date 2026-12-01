package org.jsapar.concurrent;

import org.jsapar.TextParser;
import org.jsapar.error.JSaParException;
import org.jsapar.model.Line;
import org.jsapar.parse.BatchingConsumer;
import org.jsapar.schema.CsvSchema;
import org.jsapar.schema.CsvSchemaCell;
import org.jsapar.schema.CsvSchemaLine;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class ParallelConsumerTest {

    @Test
    void allItemsAreHandledWhenClosed() {
        Set<Integer> handled = ConcurrentHashMap.newKeySet();
        try (ExecutorService executor = Executors.newFixedThreadPool(4);
             ParallelConsumer<Integer> parallel = new ParallelConsumer<>(3, executor, handled::add)) {
            IntStream.range(0, 1000).boxed().forEach(parallel);
        }
        assertEquals(IntStream.range(0, 1000).boxed().collect(Collectors.toSet()), handled);
    }

    @Test
    void itemsAreHandledInParallel() throws InterruptedException {
        CountDownLatch allStarted = new CountDownLatch(3);
        Set<Boolean> results = ConcurrentHashMap.newKeySet();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
             ParallelConsumer<String> parallel = new ParallelConsumer<>(3, executor, s -> {
                 allStarted.countDown();
                 try {
                     results.add(allStarted.await(5, TimeUnit.SECONDS)); // Only true if all three run at once.
                 } catch (InterruptedException e) {
                     throw new RuntimeException(e);
                 }
             })) {
            List.of("a", "b", "c").forEach(parallel);
        }
        assertEquals(Set.of(true), results);
    }

    @Test
    void maxParallelIsNotExceeded() {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
             ParallelConsumer<Integer> parallel = new ParallelConsumer<>(2, executor, i -> {
                 maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                 try {
                     Thread.sleep(1);
                 } catch (InterruptedException e) {
                     throw new RuntimeException(e);
                 }
                 running.decrementAndGet();
             })) {
            IntStream.range(0, 50).boxed().forEach(parallel);
        }
        assertTrue(maxRunning.get() <= 2, "Max running was " + maxRunning.get());
    }

    @Test
    void downstreamFailureIsThrownByClose() {
        IllegalStateException cause = new IllegalStateException("Failed");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            ParallelConsumer<String> parallel = new ParallelConsumer<>(2, executor, s -> {
                throw cause;
            });
            parallel.accept("a");
            JSaParException e = assertThrows(JSaParException.class, parallel::close);
            assertSame(cause, e.getCause());
            assertThrows(JSaParException.class, () -> parallel.accept("b"), "Still failed");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void downstreamFailureStopsFurtherItems() {
        AtomicInteger calls = new AtomicInteger();
        ParallelConsumer<Integer> parallel = new ParallelConsumer<>(1, Runnable::run, i -> {
            calls.incrementAndGet();
            throw new IllegalStateException("Failed");
        });
        parallel.accept(1);
        assertThrows(JSaParException.class, () -> parallel.accept(2));
        assertEquals(1, calls.get());
    }

    @Test
    void rejectedTaskReleasesItsSlot() {
        ParallelConsumer<String> parallel = new ParallelConsumer<>(1, r -> {
            throw new RejectedExecutionException("Rejected");
        }, s -> {});
        assertThrows(RejectedExecutionException.class, () -> parallel.accept("a"));
        assertThrows(RejectedExecutionException.class, () -> parallel.accept("b"), "Did not block");
        parallel.close(); // Does not block either.
    }

    @Test
    void invalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new ParallelConsumer<String>(0, Runnable::run, s -> {}));
        assertThrows(NullPointerException.class, () -> new ParallelConsumer<String>(1, null, s -> {}));
        assertThrows(NullPointerException.class, () -> new ParallelConsumer<String>(1, Runnable::run, null));
    }

    @Test
    void parseInParallelBatches() throws IOException {
        CsvSchema schema = CsvSchema.builder()
                .withLine(CsvSchemaLine.builder("Person")
                        .withCell(new CsvSchemaCell("Name"))
                        .build())
                .build();
        TextParser parser = new TextParser(schema);
        Set<String> names = ConcurrentHashMap.newKeySet();
        AtomicInteger batchCount = new AtomicInteger();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
             ParallelConsumer<List<Line>> parallel = new ParallelConsumer<>(2, executor, lines -> {
                 batchCount.incrementAndGet();
                 lines.forEach(l -> names.add(l.getCell("Name").orElseThrow().getStringValue()));
             });
             BatchingConsumer<Line> batcher = new BatchingConsumer<>(2, parallel)) {
            parser.parseForEach(new StringReader("Anna\nBertil\nCesar\nDavid\nErik"), batcher);
        }
        assertEquals(3, batchCount.get());
        assertEquals(Set.of("Anna", "Bertil", "Cesar", "David", "Erik"), names);
    }
}
