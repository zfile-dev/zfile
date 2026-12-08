package im.zhaojun.zfile.module.monitor.model.result;

/**
 * 当前进程按北京时间自然日累计的有效 RSS 采样，重复上报时以较大的采样数更新。
 *
 * @param   statDate
 *          采样日期
 * @param   sampleCount
 *          有效采样数
 * @param   processRssByteSum
 *          RSS 字节数之和
 */
public record ProcessMemorySample(String statDate, int sampleCount, long processRssByteSum) {

}