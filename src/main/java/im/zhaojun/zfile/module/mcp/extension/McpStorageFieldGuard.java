package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;

import java.util.Collection;
import java.util.Set;

public interface McpStorageFieldGuard {

    /** definitions 来自当前存储源的 StorageSourceSupport，submittedFields 只含本次显式提交的字段。 */
    void check(Collection<StorageSourceParamDef> definitions, Set<String> submittedFields);

}