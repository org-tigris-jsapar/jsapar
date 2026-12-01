package org.jsapar.parse;

import org.jsapar.TextParser;
import org.jsapar.model.Line;
import org.jsapar.schema.CsvSchema;
import org.jsapar.schema.CsvSchemaCell;
import org.jsapar.schema.CsvSchemaLine;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class BatchingConsumerTest {

    private final List<List<String>> batches = new ArrayList<>();

    @Test
    void fullBatchesArePassedOnWhenComplete() {
        BatchingConsumer<String> batcher = new BatchingConsumer<>(2, batches::add);
        batcher.accept("a");
        assertTrue(batches.isEmpty());
        batcher.accept("b");
        assertEquals(List.of(List.of("a", "b")), batches);
        batcher.accept("c");
        batcher.accept("d");
        assertEquals(List.of(List.of("a", "b"), List.of("c", "d")), batches);
        batcher.flush();
        assertEquals(2, batches.size(), "Nothing to flush");
    }

    @Test
    void lastPartialBatchIsPassedOnWhenFlushed() {
        BatchingConsumer<String> batcher = new BatchingConsumer<>(3, batches::add);
        List.of("a", "b", "c", "d").forEach(batcher);
        assertEquals(List.of(List.of("a", "b", "c")), batches);
        batcher.flush();
        assertEquals(List.of(List.of("a", "b", "c"), List.of("d")), batches);
    }

    @Test
    void closeFlushes() {
        try (BatchingConsumer<String> batcher = new BatchingConsumer<>(10, batches::add)) {
            batcher.accept("a");
        }
        assertEquals(List.of(List.of("a")), batches);
    }

    @Test
    void emptyFlushPassesNothing() {
        new BatchingConsumer<String>(1, batches::add).flush();
        assertTrue(batches.isEmpty());
    }

    @Test
    void batchSizeOne() {
        BatchingConsumer<String> batcher = new BatchingConsumer<>(1, batches::add);
        batcher.accept("a");
        batcher.accept("b");
        assertEquals(List.of(List.of("a"), List.of("b")), batches);
    }

    @Test
    void eachBatchIsANewModifiableList() {
        BatchingConsumer<String> batcher = new BatchingConsumer<>(1, batches::add);
        batcher.accept("a");
        batcher.accept("b");
        assertNotSame(batches.get(0), batches.get(1));
        batches.get(0).clear();
        assertEquals(List.of("b"), batches.get(1));
    }

    @Test
    void downstreamOfSupertype() {
        List<List<? extends Number>> numberBatches = new ArrayList<>();
        java.util.function.Consumer<List<? extends Number>> downstream = numberBatches::add;
        try (BatchingConsumer<Integer> batcher = new BatchingConsumer<>(2, downstream)) {
            IntStream.rangeClosed(1, 3).boxed().forEach(batcher);
        }
        assertEquals(List.of(List.of(1, 2), List.of(3)), numberBatches);
    }

    @Test
    void batchIsDiscardedWhenDownstreamFails() {
        BatchingConsumer<String> batcher = new BatchingConsumer<>(2, b -> {
            batches.add(b);
            throw new IllegalStateException("Failed");
        });
        batcher.accept("a");
        assertThrows(IllegalStateException.class, () -> batcher.accept("b"));
        batcher.close(); // Nothing left to pass on.
        assertEquals(List.of(List.of("a", "b")), batches);
    }

    @Test
    void invalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new BatchingConsumer<String>(0, batches::add));
        assertThrows(IllegalArgumentException.class, () -> new BatchingConsumer<String>(-1, batches::add));
        assertThrows(NullPointerException.class, () -> new BatchingConsumer<String>(1, null));
    }

    @Test
    void parseLinesInBatches() throws IOException {
        CsvSchema schema = CsvSchema.builder()
                .withLine(CsvSchemaLine.builder("Person")
                        .withCell(new CsvSchemaCell("Name"))
                        .build())
                .build();
        TextParser parser = new TextParser(schema);
        List<List<Line>> lineBatches = new ArrayList<>();
        try (BatchingConsumer<Line> batcher = new BatchingConsumer<>(2, lineBatches::add)) {
            parser.parseForEach(new StringReader("Anna\nBertil\nCesar"), batcher);
        }
        assertEquals(2, lineBatches.size());
        assertEquals(List.of("Anna", "Bertil"),
                lineBatches.get(0).stream().map(l -> l.getCell("Name").orElseThrow().getStringValue()).toList());
        assertEquals("Cesar", lineBatches.get(1).getFirst().getCell("Name").orElseThrow().getStringValue());
    }
}
