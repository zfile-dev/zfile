package im.zhaojun.zfile.module.storage.tus;

import cn.hutool.core.io.unit.DataSizeUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import me.desair.tus.server.HttpMethod;
import me.desair.tus.server.TusFileUploadService;
import me.desair.tus.server.exception.MaxUploadLengthExceededException;
import me.desair.tus.server.exception.TusException;
import me.desair.tus.server.util.TusServletRequest;
import me.desair.tus.server.util.TusServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 将 tus 单文件大小超限错误转换为包含明确大小限制的 JSON 响应。
 */
class ZFileTusFileUploadService extends TusFileUploadService {

    private long maxUploadSize;

    /**
     * 配置单文件上限，同时保留用于错误提示的限制值。
     *
     * @param   maxUploadSize
     *          单文件最大字节数
     * @return  当前 tus 服务
     */
    @Override
    public TusFileUploadService withMaxUploadSize(Long maxUploadSize) {
        super.withMaxUploadSize(maxUploadSize);
        this.maxUploadSize = maxUploadSize;
        return this;
    }

    @Override
    protected void processTusException(HttpMethod method, TusServletRequest request,
                                       TusServletResponse response, String ownerKey,
                                       TusException exception) throws IOException {
        if (!(exception instanceof MaxUploadLengthExceededException)) {
            super.processTusException(method, request, response, ownerKey, exception);
            return;
        }

        // 保留 tus 的错误响应头及数据清理，仅替换会触发容器通用错误页的 sendError。
        super.processTusException(method, request, new TusServletResponse(response) {

            /**
             * 返回大小限制说明，并使用 JSON 的实际字节数设置响应长度。
             *
             * @param   status
             *          tus HTTP 状态码
             * @param   message
             *          tus 原始错误说明
             */
            @Override
            public void sendError(int status, String message) throws IOException {
                String detail = "文件超过系统限制，单文件上限 " + DataSizeUtil.format(maxUploadSize);
                byte[] body = JsonUtil.toJson(Map.of(
                        "code", ErrorCode.BIZ_UPLOAD_FILE_SIZE_EXCEED.getCode(),
                        "msg", detail)).getBytes(StandardCharsets.UTF_8);
                setStatus(status);
                setContentType("application/json;charset=UTF-8");
                // tus 的错误处理器预设 Content-Length: 0，必须覆盖才能发送响应正文。
                setContentLength(body.length);
                getOutputStream().write(body);
                getOutputStream().flush();
            }

        }, ownerKey, exception);
    }

}