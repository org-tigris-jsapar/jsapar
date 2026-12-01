package org.jsapar.parse;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Collects items into batches and passes each batch on to the downstream consumer as a list once it contains the
 * batch size number of items. Useful when items, for instance parsed lines or beans, are to be handled in chunks, such
 * as when inserting them into a database in batches.
 * <p>
 * Each batch is a new list that the downstream consumer may keep or modify. The items are passed on in the same order
 * as they were added.
 * <p>
 * A batch that is not full is passed on when {@link #flush()} or {@link #close()} is called, so one of them must be
 * called when there are no more items, or the last items are never passed on. For instance:
 * <pre>{@code
 *     try (BatchingConsumer<Line> batcher = new BatchingConsumer<>(1000, lines -> repository.insertAll(lines))) {
 *         parser.parseForEach(reader, batcher);
 *     }
 * }</pre>
 * This class is not thread safe.
 * @param <T> The type of the items to batch.
 * @since 2.5
 */
public final class BatchingConsumer<T> implements Consumer<T>, AutoCloseable {

    private final int batchSize;
    private final Consumer<? super List<T>> downstream;
    private List<T> batch;

    /**
     * @param batchSize  The number of items in each batch. Must be at least 1.
     * @param downstream The consumer that receives each batch of items.
     * @throws IllegalArgumentException If batchSize is less than 1.
     */
    public BatchingConsumer(int batchSize, Consumer<? super List<T>> downstream) {
        if (batchSize < 1)
            throw new IllegalArgumentException("Batch size must be at least 1 but was " + batchSize);
        this.batchSize = batchSize;
        this.downstream = Objects.requireNonNull(downstream);
        this.batch = newBatch();
    }

    /**
     * Adds an item to the current batch. When the batch is full, it is passed on to the downstream consumer.
     * @param item The item to add.
     */
    @Override
    public void accept(T item) {
        batch.add(item);
        if (batch.size() >= batchSize)
            flush();
    }

    /**
     * Passes the current batch on to the downstream consumer, even if it is not full. Nothing is passed on if the
     * current batch is empty. Must be called when there are no more items to add.
     * <p>
     * If the downstream consumer throws an exception, the batch is discarded, so it is not passed on again by a
     * later call to this method or to {@link #close()}.
     */
    public void flush() {
        if (batch.isEmpty())
            return;
        List<T> full = batch;
        batch = newBatch();
        downstream.accept(full);
    }

    /**
     * Same as {@link #flush()}. Note that a try-with-resources statement calls this method also when its block
     * ends with an exception, so the items added before the exception are passed on. If they should be dropped when an
     * exception is thrown, do not use try-with-resources but call {@link #flush()} after the last item instead.
     */
    @Override
    public void close() {
        flush();
    }

    /**
     * @return The number of items in each batch.
     */
    public int getBatchSize() {
        return batchSize;
    }

    private List<T> newBatch() {
        return new ArrayList<>(Math.min(batchSize, 1024));
    }
}
