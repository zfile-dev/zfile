package im.zhaojun.zfile.module.log.event;

import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import lombok.Getter;

/**
 * 直链、短链和代理下载完成后发布，由 {@link DownloadLogEventListener} 交给下载日志服务写入。
 *
 * @author zhaojun
 */
@Getter
public class DownloadLogEvent {

    private final DownloadLog downloadLog;

    public DownloadLogEvent(DownloadLog downloadLog) {
        this.downloadLog = downloadLog;
    }

}