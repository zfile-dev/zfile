package im.zhaojun.zfile.module.storage.support;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;

import java.util.Date;

/**
 * 百度网盘响应校验与错误码转换，含义见<a href="https://pan.baidu.com/union/doc/okumlx17r">开放平台文档</a>。
 *
 * @author zhaojun
 */
public final class BaiduNetdiskApiSupport {

    /**
     * 百度网盘要求的统一 User-Agent. dlink 下载强制要求(否则命中防盗链 errno 31326), 其余接口对齐官方示例.
     */
    public static final String USER_AGENT = "pan.baidu.com";

    private BaiduNetdiskApiSupport() {
    }

    /**
     * 校验百度网盘接口响应, errno 非 0 时按错误码翻译抛出对应异常.
     *
     * @param   response
     *          接口响应 JSON 对象
     */
    public static void checkResponse(ObjectNode response) {
        int errno = response.path("errno").asInt(0);
        if (errno == 0) {
            return;
        }
        throw translateErrno(errno, response.path("errmsg").asText(""));
    }

    /**
     * 校验 filemanager 文件管理接口响应中的逐文件结果.
     * <p>
     * 外层 errno 为 0 不代表每个文件操作成功, info 数组内每个条目有独立 errno, 非 0 同样按错误码翻译抛出.
     *
     * @param   response
     *          filemanager 接口响应 JSON 对象
     */
    public static void checkFileManagerInfo(ObjectNode response) {
        JsonNode info = response.get("info");
        if (info == null || !info.isArray()) {
            return;
        }
        for (JsonNode item : info) {
            int itemErrno = item.path("errno").asInt(0);
            if (itemErrno != 0) {
                throw translateErrno(itemErrno, item.path("path").asText(""));
            }
        }
    }

    /**
     * 将百度网盘 errno 错误码翻译为对应异常.
     *
     * @param   errno
     *          百度网盘错误码
     *
     * @param   errmsg
     *          百度网盘错误消息(或附加上下文)
     *
     * @return  翻译后的异常
     */
    public static RuntimeException translateErrno(int errno, String errmsg) {
        return switch (errno) {
            case -9, 31066 -> new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            case -6, 31045 -> new BizException(ErrorCode.SYSTEM_ERROR, "百度网盘令牌无网盘授权(scope 仅 basic)或已失效 (errno: " + errno
                    + "). 可用 uinfo 接口自检, 并确认应用已在 pan.baidu.com/union 开通网盘文件接口权限、授权账号为开发者本人或已添加的测试用户, 然后重新授权");
            case 31034 -> new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT, "百度网盘接口命中频控, 请降低请求频率后重试 (errno: 31034)");
            case -8, 31061 -> new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, "百度网盘中文件或目录已存在 (errno: " + errno + ")");
            case -10 -> new BizException(ErrorCode.SYSTEM_ERROR, "百度网盘容量不足 (errno: -10)");
            case 20011, 20012 -> new BizException(ErrorCode.SYSTEM_ERROR, "百度网盘应用未通过上线审核, 授权用户数或调用频率受限 (errno: " + errno + ")");
            case 31064 -> new BizException(ErrorCode.SYSTEM_ERROR, "百度网盘上传路径越权, 请使用 /apps/{应用名称} 目录或为应用申请更高权限 (errno: 31064)");
            default -> new SystemException("请求百度网盘接口失败, errno: " + errno + ", errmsg: " + errmsg);
        };
    }

    /**
     * 将 list 条目转换为文件项，下载地址由调用方按使用场景填充。
     *
     * @param   item
     *          list 接口返回的单个条目 JSON
     *
     * @param   folderPath
     *          条目所在目录路径(ZFile 视角的相对路径)
     *
     * @return  文件项结果
     */
    public static FileItemResult listItemToFileItem(JsonNode item, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(item.path("server_filename").asText());
        if (item.path("isdir").asInt(0) == 1) {
            fileItemResult.setType(FileTypeEnum.FOLDER);
        } else {
            fileItemResult.setType(FileTypeEnum.FILE);
            fileItemResult.setSize(item.path("size").asLong(0));
        }
        if (item.has("server_mtime")) {
            // server_mtime 为 Unix 秒级时间戳
            fileItemResult.setTime(new Date(item.get("server_mtime").asLong() * 1000));
        }
        fileItemResult.setPath(folderPath);
        return fileItemResult;
    }

}