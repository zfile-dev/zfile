package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Set;

@Component
public class OpenSourceMcpStorageFieldGuard implements McpStorageFieldGuard {

    @Override
    public void check(Collection<StorageSourceParamDef> definitions, Set<String> submittedFields) {
    }

}