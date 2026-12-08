package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.result.FileItemResult;

import java.util.List;

/**
 * 从文件列表中移除系统自用、对当前用户不可见的条目。
 *
 * @author zhaojun
 */
public interface SystemEntryFilter {

    /**
     * 过滤文件列表。
     *
     * @param   items
     *          文件列表
     * @return  过滤后的列表
     */
    List<FileItemResult> filter(List<FileItemResult> items);

}