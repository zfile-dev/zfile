package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.module.storage.context.AccessRuleTrace;
import cn.hutool.core.util.ObjectUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 存储源密码配置 Service
 *
 * @author zhaojun
 */
@Service
@Slf4j
public class PasswordConfigService {

    @Resource
    private PasswordConfigQueryService passwordConfigQueryService;

    @Resource
    private PasswordConfigCommandService passwordConfigCommandService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private AuditLogService auditLogService;


    /**
     * 监听存储源删除事件，根据存储源 id 删除相关的密码设置
     *
     * @param   storageSourceDeleteEvent
     *          存储源删除事件
     */
    @EventListener
    public void onStorageSourceDelete(StorageSourceDeleteEvent storageSourceDeleteEvent) {
        Integer storageId = storageSourceDeleteEvent.getId();
        int updateRows = passwordConfigCommandService.deleteByStorageId(storageId);
        if (log.isDebugEnabled()) {
            log.debug("删除存储源 [id {}, name: {}, type: {}] 时，关联删除存储源密码设置 {} 条",
                    storageId,
                    storageSourceDeleteEvent.getName(),
                    storageSourceDeleteEvent.getType().getDescription(),
                    updateRows);
        }
    }

    /**
     * 校验密码
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   path
     *          请求路径(全路径，包含用户目录)
     *
     * @param   inputPassword
     *          用户输入的密码
     *
     * @return  校验结果, 未通过时携带对应错误码
     *
     * @throws  BizException
     *          规则表达式无法匹配，见 {@link StorageRuleMatcher}
     */
    public VerifyResultDTO verifyPassword(Integer storageId, String path, String inputPassword) {
        boolean isIgnorePassword = userStorageSourceService.hasCurrentUserStorageOperatorPermission(storageId, FileOperatorTypeEnum.IGNORE_PASSWORD);
        if (isIgnorePassword) {
            log.debug("权限配置忽略密码校验, 请求路径: {}, 存储源 ID: {}", path, storageId);
            return VerifyResultDTO.success();
        }

        // 分享场景下，若分享自身配置为「忽略文件夹密码」，跳过校验
        if (isShareIgnoringFolderPassword()) {
            log.debug("分享自身配置忽略文件夹密码, 请求路径: {}, 存储源 ID: {}, shareKey: {}",
                    path, storageId, ShareAccessContext.getShareKey());
            return VerifyResultDTO.success();
        }

        List<PasswordConfig> passwordConfigList = passwordConfigQueryService.findByStorageId(storageId);

        if (CollectionUtils.isEmpty(passwordConfigList)) {
            log.debug("密码规则列表为空, 请求路径: {}, 存储源 ID: {}", path, storageId);
            return VerifyResultDTO.success();
        }

        int matched = StorageRuleMatcher.firstMatchIndex(passwordConfigList, passwordConfig -> path, new Date(),
                ruleName(storageId));
        if (matched < 0) {
            log.debug("校验文件夹密码 path: {}, 没有匹配的表达式, 不进行密码校验.", path);
            return VerifyResultDTO.success();
        }

        PasswordConfig passwordConfig = passwordConfigList.get(matched);
        AccessRuleTrace.hit("password", passwordConfig.getId(), "REQUIRE_PASSWORD");
        String expression = passwordConfig.getExpression();
        if (StringUtils.isEmpty(inputPassword)) {
            log.debug("密码规则匹配, 但未输入密码；表达式: {}, 请求路径: {}, 存储源 ID: {}",
                    expression, path, storageId);
            return VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED);
        }

        if (matchPassword(passwordConfig.getPassword(), inputPassword)) {
            log.debug("密码规则匹配, 密码校验通过；表达式: {}, 请求路径: {}, 存储源 ID: {}",
                    expression, path, storageId);
            return VerifyResultDTO.success(expression);
        }

        log.debug("密码规则匹配, 但输入密码与预期密码不同；表达式: {}, 请求路径: {}, 存储源 ID: {}",
                expression, path, storageId);
        return VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR);
    }

    /**
     * 记录文件夹密码校验失败审计。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   path
     *          校验密码的目录
     *
     * @param   fileOrFolderName
     *          被操作的文件或文件夹名称，为 null 时明细不含该项
     *
     * @param   scene
     *          校验场景
     *
     * @param   resourceName
     *          审计资源名称
     *
     * @param   verifyResultDTO
     *          未通过的校验结果
     */
    public void recordVerifyFail(String storageKey, String path, String fileOrFolderName, String scene,
                                 String resourceName, VerifyResultDTO verifyResultDTO) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("storageKey", storageKey);
        detail.put("path", path);
        if (fileOrFolderName != null) {
            detail.put("fileOrFolderName", fileOrFolderName);
        }
        detail.put("scene", scene);
        detail.put("reason", verifyResultDTO.getErrorCode().getMessage());
        auditLogService.fail(AuditLogActionEnum.FILE_PASSWORD_VERIFY_FAIL, "FILE", null, resourceName,
                "文件夹密码校验失败", detail);
    }


    /**
     * 批量匹配受密码规则保护的文件夹，不验证密码；规则与权限信息每次调用只查询一次。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   operatorUserId
     *          操作者用户 ID，分享模式下为分享创建者，非分享场景为 null
     *
     * @param   folderFullPaths
     *          待判定的文件夹全路径集合（含用户基目录）
     *
     * @return  其中处于密码保护规则下的全路径集合；忽略密码或无规则时返回空集
     */
    public Set<String> resolveProtectedFolderPaths(Integer storageId, Integer operatorUserId, Collection<String> folderFullPaths) {
        if (CollectionUtils.isEmpty(folderFullPaths)) {
            return Collections.emptySet();
        }

        // 是否忽略密码校验，每次调用只判定一次
        if (isIgnorePasswordVerify(storageId, operatorUserId)) {
            return Collections.emptySet();
        }

        // 规则列表查询一次（已缓存），无规则直接返回
        List<PasswordConfig> passwordConfigList = passwordConfigQueryService.findByStorageId(storageId);
        if (CollectionUtils.isEmpty(passwordConfigList)) {
            return Collections.emptySet();
        }

        // 逐路径仅做 Glob 匹配
        Date now = new Date();
        String ruleName = ruleName(storageId);
        Set<String> protectedPaths = new HashSet<>();
        for (String folderFullPath : folderFullPaths) {
            if (StorageRuleMatcher.firstMatchIndex(passwordConfigList, passwordConfig -> folderFullPath, now, ruleName) >= 0) {
                protectedPaths.add(folderFullPath);
            }
        }
        return protectedPaths;
    }


    /**
     * 判断当前请求是否应忽略文件夹密码校验.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   operatorUserId
     *          操作者用户 ID，分享模式下为分享创建者，非分享场景为 null
     *
     * @return  true 表示应忽略密码校验
     */
    private boolean isIgnorePasswordVerify(Integer storageId, Integer operatorUserId) {
        // 当前请求用户拥有忽略密码权限
        if (userStorageSourceService.hasCurrentUserStorageOperatorPermission(storageId, FileOperatorTypeEnum.IGNORE_PASSWORD)) {
            return true;
        }
        // 分享模式下分享创建者拥有忽略密码权限
        if (operatorUserId != null
                && userStorageSourceService.hasUserStorageOperatorPermission(operatorUserId, storageId, FileOperatorTypeEnum.IGNORE_PASSWORD)) {
            return true;
        }
        // 分享自身配置为忽略文件夹密码
        return isShareIgnoringFolderPassword();
    }


    private static String ruleName(Integer storageId) {
        return "存储源 " + storageId + " 的密码规则";
    }


    /**
     * 判断当前分享访问是否配置为忽略文件夹密码；非分享访问时返回 false.
     *
     * @return  true 表示应当忽略文件夹密码校验
     */
    private boolean isShareIgnoringFolderPassword() {
        return ShareAccessContext.isShareIgnoreFolderPassword();
    }


    /**
     * 校验两个密码是否相同, 忽略空白字符
     *
     * @param   expectedPasswordContent
     *          预期密码
     *
     * @param   password
     *          实际输入密码
     *
     * @return  是否匹配
     */
    private boolean matchPassword(String expectedPasswordContent, String password) {
        if (Objects.equals(expectedPasswordContent, password)) {
            return true;
        }

        // 如果预期密码或输入密码为空, 则不匹配
        if (ObjectUtil.hasNull(expectedPasswordContent, password)) {
            return false;
        }

        expectedPasswordContent = StringUtils.removeAllLineBreaksAndTrim(expectedPasswordContent);
        password = StringUtils.removeAllLineBreaksAndTrim(password);
        return Objects.equals(expectedPasswordContent, password);
    }


    /**
     * 监听存储源复制事件, 复制存储源时, 复制存储源密码设置
     *
     * @param   storageSourceCopyEvent
     *          存储源复制事件
     */
    @EventListener
    public void onStorageSourceCopy(StorageSourceCopyEvent storageSourceCopyEvent) {
        Integer fromId = storageSourceCopyEvent.getFromId();
        Integer newId = storageSourceCopyEvent.getNewId();

        List<PasswordConfig> passwordConfigList = passwordConfigQueryService.findByStorageId(fromId);
        passwordConfigCommandService.copyToStorageId(newId, passwordConfigList);

        log.info("复制存储源 ID 为 {} 的存储源密码设置到存储源 ID 为 {} 成功, 共 {} 条", fromId, newId, passwordConfigList.size());
    }

}