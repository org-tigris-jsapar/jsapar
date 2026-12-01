package org.jsapar.concurrent;

import org.jsapar.error.JSaParException;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Passes each item on to the downstream consumer in a separate task run by an executor, so that several items are
 * handled in parallel. At most the given max parallel number of items are handled at the same time. When that many
 * items are being handled, {@link #accept(Object)} blocks until one of them is done, which limits both the number of
 * threads used and the number of items held in memory.
 * <p>
 * The downstream consumer is called from several threads at the same time, so it must be thread safe. Items are not
 * necessarily handled in the order they were added.
 * <p>
 * {@link #close()} must be called when there are no more items. It waits until all items are handled. Combined with
 * the {@link org.jsapar.parse.BatchingConsumer}, batches of lines can, for instance, be stored in a database in
 * parallel:
 * <pre>{@code
 *     try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
 *          ParallelConsumer<List<Line>> parallel = new ParallelConsumer<>(4, executor, repository::insertAll);
 *          BatchingConsumer<Line> batcher = new BatchingConsumer<>(1000, parallel)) {
 *         parser.parseForEach(reader, batcher);
 *     }
 * }</pre>
 * Resources in a try-with-resources statement are closed in reverse order, so the last batch is passed on before all
 * tasks are waited for.
 * <p>
 * If the downstream consumer throws an exception, no more items are passed on to it, and the next call to
 * {@link #accept(Object)} or {@link #close()}, and every call after that, throws a {@link JSaParException} with the
 * first exception as cause. Items that were added before the failure but not yet handled are skipped.
 * <p>
 * The methods of this class are meant to be called from one thread only, normally the parsing thread.
 * @param <T> The type of the items.
 * @since 2.5
 */
public final class ParallelConsumer<T> implements Consumer<T>, AutoCloseable {

    private final int maxParallel;
    private final Executor executor;
    private final Consumer<? super T> downstream;
    /** One permit for each item that may be handled at the same time. */
    private final Semaphore permits;
    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    /**
     * @param maxParallel The maximum number of items that are handled at the same time. Must be at least 1. The
     *                    actual number may be lower if the executor has fewer threads.
     * @param executor    The executor that runs the tasks that call the downstream consumer. It is not shut down by
     *                    this class. It must either run every task that it accepts or throw a
     *                    {@link RejectedExecutionException}. A task that is silently discarded, for instance by a
     *                    {@link java.util.concurrent.ThreadPoolExecutor.DiscardPolicy} or by calling
     *                    {@link java.util.concurrent.ExecutorService#shutdownNow()} while tasks are queued, is never
     *                    counted as done, so {@link #close()} blocks forever.
     * @param downstream  The consumer that is called for each item. Must be thread safe.
     * @throws IllegalArgumentException If maxParallel is less than 1.
     */
    public ParallelConsumer(int maxParallel, Executor executor, Consumer<? super T> downstream) {
        if (maxParallel < 1)
            throw new IllegalArgumentException("Max parallel must be at least 1 but was " + maxParallel);
        this.maxParallel = maxParallel;
        this.executor = Objects.requireNonNull(executor);
        this.downstream = Objects.requireNonNull(downstream);
        this.permits = new Semaphore(maxParallel);
    }

    /**
     * Passes the item on to the downstream consumer in a task run by the executor. Blocks while the max parallel
     * number of items are being handled.
     * @param item The item to pass on.
     * @throws JSaParException            If the downstream consumer has failed for a previous item, or if the
     *                                    thread was interrupted while waiting.
     * @throws RejectedExecutionException If the executor does not accept the task.
     */
    @Override
    public void accept(T item) {
        checkFailure();
        acquire(1);
        if (failure.get() != null) { // Failed while waiting.
            permits.release();
            checkFailure();
        }
        try {
            executor.execute(() -> handle(item));
        } catch (RuntimeException | Error e) {
            permits.release();
            throw e;
        }
    }

    private void handle(T item) {
        try {
            if (failure.get() == null)
                downstream.accept(item);
        } catch (Throwable e) {
            failure.compareAndSet(null, e);
        } finally {
            permits.release();
        }
    }

    /**
     * Waits until all items that have been added are handled.
     * @throws JSaParException If the downstream consumer has failed for any of the items, or if the thread was
     *                         interrupted while waiting.
     */
    @Override
    public void close() {
        acquire(maxParallel);
        permits.release(maxParallel);
        checkFailure();
    }

    /**
     * @return The maximum number of items that are handled at the same time.
     */
    public int getMaxParallel() {
        return maxParallel;
    }

    private void acquire(int count) {
        try {
            permits.acquire(count);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new JSaParException("Interrupted while waiting for parallel consumer tasks to complete", e);
        }
    }

    private void checkFailure() {
        Throwable e = failure.get();
        if (e != null)
            throw new JSaParException("Exception in parallel consumer task", e);
    }
}
