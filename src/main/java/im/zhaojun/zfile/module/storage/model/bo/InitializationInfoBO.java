package im.zhaojun.zfile.module.storage.model.bo;

import cn.hutool.cache.Cache;
import cn.hutool.cache.CacheUtil;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "存储源初始化状态信息")
public class InitializationInfoBO {

    private static final Cache<Integer, InitializationInfoBO> INITIALIZATION_INFO_CACHE = CacheUtil.newFIFOCache(1024);

    @Schema(title = "是否初始化成功")
    private boolean success;

    @Schema(title = "错误消息（初始化失败时）")
    private String msg;

    public static InitializationInfoBO success() {
        InitializationInfoBO info = new InitializationInfoBO();
        info.setSuccess(true);
        return info;
    }

    public static InitializationInfoBO fail(String msg) {
        InitializationInfoBO info = new InitializationInfoBO();
        info.setSuccess(false);
        info.setMsg(msg);
        return info;
    }

    public static void putInitializationInfo(Integer storageId, InitializationInfoBO info) {
        INITIALIZATION_INFO_CACHE.put(storageId, info);
    }

    public static InitializationInfoBO getInitializationInfo(Integer storageId) {
        return INITIALIZATION_INFO_CACHE.get(storageId);
    }

    public static void removeInitializationInfo(Integer storageId) {
        INITIALIZATION_INFO_CACHE.remove(storageId);
    }

}