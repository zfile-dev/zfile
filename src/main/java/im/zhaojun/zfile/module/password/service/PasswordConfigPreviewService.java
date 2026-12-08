package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.request.PasswordConfigPreviewRequest;
import im.zhaojun.zfile.module.storage.model.dto.FolderRulePreviewDTO;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.FolderRulePreviewSupport;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 密码文件夹规则效果预览服务.
 * 与访问校验一致, 按存储源内的完整路径(含用户根目录)依次匹配, 第一条处于生效期内的命中规则决定密码.
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class PasswordConfigPreviewService {

    private final FolderRulePreviewSupport folderRulePreviewSupport;

    private final PasswordRuleAssembler passwordRuleAssembler;

    /**
     * 按指定身份、时间点和草稿规则预览存储源当前目录的密码保护情况.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   request
     *          预览请求
     *
     * @return  当前目录及子目录命中的规则
     */
    public FolderRulePreviewDTO preview(Integer storageId, PasswordConfigPreviewRequest request) {
        List<PasswordConfig> rules = request.getRules();
        rules.forEach(passwordRuleAssembler::fillForPersist);
        return folderRulePreviewSupport.preview(storageId, request, FileOperatorTypeEnum.IGNORE_PASSWORD,
                (visiblePath, storagePath, at) -> {
                    int matched = StorageRuleMatcher.firstMatchIndex(rules, rule -> storagePath, at, "密码规则");
                    return matched < 0 ? null : matched;
                });
    }

}