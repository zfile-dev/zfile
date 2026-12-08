package im.zhaojun.zfile.core.exception.biz;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 执行未授权存储操作时的异常。
 *
 * @author zhaojun
 */
@Getter
public class StorageSourceIllegalOperationBizException extends BizException {

    private final Integer storageId;

    private final String action;

    /**
     * 构造包含具体权限名称的拒绝操作异常。
     *
     * @param   storageId
     *          存储源 ID
     * @param   action
     *          缺少的操作权限标识
     * @param   actionName
     *          缺少的操作权限名称
     */
    public StorageSourceIllegalOperationBizException(Integer storageId, String action, String actionName) {
        super(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION,
                "缺少「" + actionName + "」权限，无法执行此操作。请联系管理员在「用户管理 → 对应用户 → 存储源授权」中检查当前存储源的权限。");
        this.storageId = storageId;
        this.action = action;
    }

}