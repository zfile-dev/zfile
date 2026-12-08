package im.zhaojun.zfile.module.monitor.scheduler;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProcessMemorySamplesTest {

    @Test
    void accumulatesExactBytesWithoutClearingOnReport() {
        ProcessMemorySamples samples = new ProcessMemorySamples();
        long start = Instant.parse("2026-11-13T00:00:00Z").toEpochMilli();
        samples.add(start, 104857601L);
        var firstReport = samples.snapshot();
        samples.add(start + 5000, 314572803L);
        samples.add(start + 10000, 0L);
        samples.add(start + 15000, -1L);

        assertEquals(2, samples.snapshot().getFirst().sampleCount());
        assertEquals(419430404L, samples.snapshot().getFirst().processRssByteSum());
        assertEquals(1, firstReport.getFirst().sampleCount());
        assertEquals(samples.snapshot(), samples.snapshot());
    }

    @Test
    void separatesShanghaiDaysAndRetainsSevenDays() {
        ProcessMemorySamples samples = new ProcessMemorySamples();
        long start = Instant.parse("2026-11-12T15:59:59Z").toEpochMilli();
        samples.add(start, 100L);
        samples.add(start + 1000, 300L);
        assertEquals("2026-11-12", samples.snapshot().getFirst().statDate());
        assertEquals("2026-11-13", samples.snapshot().getLast().statDate());
        assertEquals(300L, samples.snapshot().getLast().processRssByteSum());

        for (int day = 1; day <= 7; day++) {
            samples.add(start + 1000 + day * 86400000L, 500L);
        }
        assertEquals(7, samples.snapshot().size());
        assertEquals("2026-11-14", samples.snapshot().getFirst().statDate());
    }

    @Test
    void failedSamplingHasNoData() {
        ProcessMemorySamples samples = new ProcessMemorySamples();
        samples.add(0, 0);
        assertTrue(samples.snapshot().isEmpty());
    }

}