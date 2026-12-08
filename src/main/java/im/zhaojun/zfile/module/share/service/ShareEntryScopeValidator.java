package im.zhaojun.zfile.module.share.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 分享条目访问范围校验器.
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class ShareEntryScopeValidator {

    /**
     * 校验目标路径是否位于分享条目范围内.
     *
     * @param   shareItem
     *          分享条目 JSON；为空表示分享根目录下的全部内容均可访问
     * @param   path
     *          相对分享根目录的目标路径
     */
    public void validatePath(String shareItem, String path) {
        FileUtils.checkPathSecurity(path);
        List<ShareEntryDTO> shareEntries = getShareEntries(shareItem);
        if (shareEntries.isEmpty()) {
            return;
        }

        String normalizedPath = StringUtils.trimSlashes(path);
        if (StrUtil.isBlank(normalizedPath)) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }

        int separatorIndex = normalizedPath.indexOf('/');
        String firstName = separatorIndex > -1 ? normalizedPath.substring(0, separatorIndex) : normalizedPath;
        boolean directFile = separatorIndex < 0;
        boolean allowed = shareEntries.stream().anyMatch(entry ->
                (entry.getType() == ShareEntryTypeEnum.FOLDER && firstName.equals(entry.getName()))
                        || (entry.getType() == ShareEntryTypeEnum.FILE && directFile
                                && firstName.equals(entry.getName())));
        if (!allowed) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
    }

    /**
     * 校验分享内的目录浏览路径。路径的首段必须是分享的文件夹条目，分享根目录由调用方按条目过滤，不经过此方法。
     *
     * @param   shareItem
     *          分享条目 JSON；为空表示分享根目录下的全部内容均可访问
     * @param   path
     *          相对分享根目录的非根目录路径
     */
    public void validateFolderPath(String shareItem, String path) {
        FileUtils.checkPathSecurity(path);
        List<ShareEntryDTO> shareEntries = getShareEntries(shareItem);
        if (shareEntries.isEmpty()) {
            return;
        }

        String normalizedPath = StringUtils.trimSlashes(path);
        int separatorIndex = normalizedPath.indexOf('/');
        String firstName = separatorIndex > -1 ? normalizedPath.substring(0, separatorIndex) : normalizedPath;
        boolean allowed = shareEntries.stream().anyMatch(entry ->
                entry.getType() == ShareEntryTypeEnum.FOLDER && firstName.equals(entry.getName()));
        if (!allowed) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
    }

    /**
     * 解析分享条目配置.
     *
     * @param   shareItem
     *          分享条目 JSON
     * @return  分享条目；空配置返回空列表，非法配置拒绝访问
     */
    public List<ShareEntryDTO> getShareEntries(String shareItem) {
        if (StrUtil.isBlank(shareItem)) {
            return List.of();
        }

        try {
            List<ShareEntryDTO> shareEntries = JsonUtil.parseArray(shareItem, ShareEntryDTO.class);
            if (shareEntries == null) {
                return List.of();
            }
            boolean containsInvalidEntry = shareEntries.stream().anyMatch(entry -> entry == null
                    || StrUtil.isBlank(entry.getName()) || entry.getType() == null);
            if (containsInvalidEntry) {
                log.warn("分享条目配置内容非法, entryCount: {}", shareEntries.size());
                throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            return shareEntries;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("分享条目配置解析失败, contentLength: {}", shareItem.length(), e);
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
    }

}