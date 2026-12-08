package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import im.zhaojun.zfile.module.readme.model.request.ReadmeConfigPreviewRequest;
import im.zhaojun.zfile.module.storage.model.dto.FolderRulePreviewDTO;
import im.zhaojun.zfile.module.storage.service.FolderRulePreviewSupport;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 目录文档规则效果预览服务.
 * 与访问时一致: 绝对路径规则按存储源内的完整路径匹配, 其余规则按用户可见路径匹配, 第一条处于生效期内的命中规则生效.
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class ReadmeConfigPreviewService {

    private final FolderRulePreviewSupport folderRulePreviewSupport;

    private final StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;

    /**
     * 按指定身份、时间点和草稿规则预览存储源当前目录及子目录显示的目录文档.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   request
     *          预览请求
     *
     * @return  当前目录及子目录命中的规则
     */
    public FolderRulePreviewDTO preview(Integer storageId, ReadmeConfigPreviewRequest request) {
        List<ReadmeConfig> rules = request.getRules();
        rules.forEach(storageRuleMatchModeAssembler::fillForPersist);
        return folderRulePreviewSupport.preview(storageId, request, null,
                (visiblePath, storagePath, at) -> {
                    int matched = StorageRuleMatcher.firstMatchIndex(rules,
                            rule -> rule.getPathMode() == ReadmePathModeEnum.ABSOLUTE ? storagePath : visiblePath,
                            at, "目录文档规则");
                    return matched < 0 ? null : matched;
                });
    }

}