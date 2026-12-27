package im.zhaojun.zfile.module.log.service;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import im.zhaojun.zfile.core.model.request.QueryDateRange;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.link.model.request.QueryDownloadLogRequest;
import im.zhaojun.zfile.module.link.model.request.QueryLoginLogRequest;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;

/** 日志列表、按条件删除和 MCP 只读查询共用筛选语义。 */
public final class LogQueryFilters {

    private LogQueryFilters() {
    }

    public static LambdaQueryWrapper<LoginLog> login(QueryLoginLogRequest request) {
        LambdaQueryWrapper<LoginLog> queryWrapper = new LambdaQueryWrapper<LoginLog>()
                .like(StringUtils.isNotEmpty(request.getUsername()), LoginLog::getUsername, request.getUsername())
                .like(StringUtils.isNotEmpty(request.getPassword()), LoginLog::getPassword, request.getPassword())
                .like(StringUtils.isNotEmpty(request.getIp()), LoginLog::getIp, request.getIp())
                .like(StringUtils.isNotEmpty(request.getUserAgent()), LoginLog::getUserAgent, request.getUserAgent())
                .like(StringUtils.isNotEmpty(request.getReferer()), LoginLog::getReferer, request.getReferer())
                .like(StringUtils.isNotEmpty(request.getResult()), LoginLog::getResult, request.getResult());
        QueryDateRange.days(request.getSearchDate()).applyTo(queryWrapper, LoginLog::getCreateTime);
        return queryWrapper;
    }

    public static LambdaQueryWrapper<DownloadLog> download(QueryDownloadLogRequest request) {
        LambdaQueryWrapper<DownloadLog> queryWrapper = new LambdaQueryWrapper<DownloadLog>()
                .eq(StringUtils.isNotEmpty(request.getStorageKey()), DownloadLog::getStorageKey, request.getStorageKey())
                .like(StringUtils.isNotEmpty(request.getPath()), DownloadLog::getPath, request.getPath())
                .in(CollUtil.isNotEmpty(request.getDownloadType()), DownloadLog::getDownloadType, request.getDownloadType())
                .like(StringUtils.isNotEmpty(request.getShortKey()), DownloadLog::getShortKey, request.getShortKey())
                .like(StringUtils.isNotEmpty(request.getIp()), DownloadLog::getIp, request.getIp())
                .like(StringUtils.isNotEmpty(request.getReferer()), DownloadLog::getReferer, request.getReferer())
                .like(StringUtils.isNotEmpty(request.getUserAgent()), DownloadLog::getUserAgent, request.getUserAgent());
        QueryDateRange.days(request.getSearchDate()).applyTo(queryWrapper, DownloadLog::getCreateTime);
        return queryWrapper;
    }

}