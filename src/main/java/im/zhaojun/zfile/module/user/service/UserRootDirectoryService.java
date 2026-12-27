package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceQueryService;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.result.UserRootDirectoryFailure;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 为从新用户模板创建的用户创建实际目录。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class UserRootDirectoryService {

    @Resource
    private UserStorageSourceMapper userStorageSourceMapper;

    @Resource
    private StorageSourceQueryService storageSourceQueryService;

    /**
     * 新用户模板中根路径含变量的存储源，按该用户已固化的根路径逐级创建目录。
     * <p>
     * 须在建号事务提交后调用：远程存储逐级列举和创建目录耗时不定，在事务内执行会一直占用数据库写锁。
     * 某个存储源创建失败时记录日志并继续处理其他存储源，账号保持已创建，由管理员按日志补建目录。
     *
     * @param   userId
     *          从新用户模板创建的用户 ID
     *
     * @return  创建失败的存储源，没有失败时为空列表
     */
    public List<UserRootDirectoryFailure> initializeTemplateRootDirectories(Integer userId) {
        Set<Integer> variableStorageIds = userStorageSourceMapper.selectExistingStorageGrants(UserConstant.NEW_USER_TEMPLATE_ID)
                .stream()
                .filter(template -> template.getRootPath() != null && template.getRootPath().contains("${"))
                .map(UserStorageSource::getStorageSourceId)
                .collect(Collectors.toSet());
        if (variableStorageIds.isEmpty()) {
            return List.of();
        }

        List<UserRootDirectoryFailure> failures = new ArrayList<>();
        for (UserStorageSource userStorageSource : userStorageSourceMapper.selectExistingStorageGrants(userId)) {
            Integer storageId = userStorageSource.getStorageSourceId();
            if (!variableStorageIds.contains(storageId)) {
                continue;
            }
            String rootPath = userStorageSource.getRootPath();
            try {
                StorageSourceContext.getByStorageId(storageId).ensureDirectoryInStorageRoot(rootPath);
            } catch (Exception e) {
                log.error("新用户目录创建失败, userId: {}, storageId: {}, path: {}", userId, storageId, rootPath, e);
                StorageSource storageSource = storageSourceQueryService.findById(storageId);
                failures.add(new UserRootDirectoryFailure(storageId, storageSource == null ? null : storageSource.getName()));
            }
        }
        return failures;
    }

}