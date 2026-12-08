package im.zhaojun.zfile.module.storage.driver.google;

import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.RequiredArgsConstructor;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

@RequiredArgsConstructor
final class GoogleDriveQueries {

    private final String driveId;

    URI byName(String name, String parentId, boolean shared) {
        String scope = shared ? "sharedWithMe = true and " : parentFilter(parentId);
        return query(scope + "name = '" + name.replace("'", "\\'") + "' and trashed = false",
                "files(id,shortcutDetails)", false, null);
    }

    URI children(String parentId, String pageToken, boolean shared) {
        String scope = shared ? "sharedWithMe = true and " : parentFilter(parentId);
        return query(scope + "trashed = false", "files(id,name,mimeType,shortcutDetails,size,modifiedTime),nextPageToken",
                true, pageToken);
    }

    private String parentFilter(String parentId) {
        return StringUtils.isEmpty(parentId) ? "" : "'" + parentId + "' in parents and ";
    }

    private URI query(String filter, String fields, boolean paged, String pageToken) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (StringUtils.isNotEmpty(driveId)) {
            params.put("driveId", driveId);
        }
        params.put("includeItemsFromAllDrives", true);
        params.put("corpora", StringUtils.isEmpty(driveId) ? "user" : "drive");
        params.put("supportsAllDrives", true);
        params.put("fields", fields);
        params.put("q", filter);
        if (paged) {
            params.put("pageSize", 1000);
        }
        if (StringUtils.isNotEmpty(pageToken)) {
            params.put("pageToken", pageToken);
        }
        return RestClientSupport.toUri("https://www.googleapis.com/drive/v3/files", params);
    }

}