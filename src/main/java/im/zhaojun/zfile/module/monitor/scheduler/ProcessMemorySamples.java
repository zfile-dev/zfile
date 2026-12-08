package im.zhaojun.zfile.module.monitor.scheduler;

import im.zhaojun.zfile.module.monitor.model.result.ProcessMemorySample;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * 保存最近七个自然日的进程内存累计值；不随上报清空，失败重试不会丢失或重复累计样本。
 */
public class ProcessMemorySamples {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final NavigableMap<LocalDate, ProcessMemorySample> days = new TreeMap<>();

    public synchronized void add(long timestamp, long rssBytes) {
        if (rssBytes <= 0) {
            return;
        }
        LocalDate day = Instant.ofEpochMilli(timestamp).atZone(ZONE).toLocalDate();
        ProcessMemorySample previous = days.get(day);
        days.put(day, new ProcessMemorySample(day.toString(), previous == null ? 1 : previous.sampleCount() + 1,
                rssBytes + (previous == null ? 0 : previous.processRssByteSum())));
        days.headMap(days.lastKey().minusDays(6), false).clear();
    }

    public synchronized List<ProcessMemorySample> snapshot() {
        return List.copyOf(days.values());
    }

}