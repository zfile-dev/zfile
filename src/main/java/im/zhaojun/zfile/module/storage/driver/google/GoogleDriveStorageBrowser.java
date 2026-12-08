package im.zhaojun.zfile.module.storage.driver.google;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Slf4j
public class GoogleDriveStorageBrowser implements StorageBrowser {

    private static final String FOLDER_MIME_TYPE = "application/vnd.google-apps.folder";

    private static final String SHORTCUT_MIME_TYPE = "application/vnd.google-apps.shortcut";

    private static final String GOOGLE_WORKSPACE_MIME_TYPE_PREFIX = "application/vnd.google-apps.";

    private static final String DRIVE_FILE_URL = "https://www.googleapis.com/drive/v3/files";

    private static final String SHARED_WITH_ME_DIRECTORY_NAME = "与我共享";

    private static final String SHARED_WITH_ME_DIRECTORY_PATH = "/" + SHARED_WITH_ME_DIRECTORY_NAME;

    private final RestClient client;

    private final String basePath;

    private final String driveId;

    private final boolean sharedWithMe;

    private final boolean loadShortcutSize;

    private final GoogleDriveQueries queries;

    public GoogleDriveStorageBrowser(RestClient client, String basePath, String driveId,
                                     boolean sharedWithMe, boolean loadShortcutSize) {
        this.client = client;
        this.basePath = basePath;
        this.driveId = driveId;
        this.sharedWithMe = sharedWithMe;
        this.loadShortcutSize = loadShortcutSize;
        this.queries = new GoogleDriveQueries(driveId);
    }

    public String requireId(StoragePath path) {
        String id = findId(path);
        if (id == null) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return id;
    }

    private String findId(StoragePath path) {
        if (isSharedWithMePath(path)) {
            return findSharedWithMeIdByPath(path.value());
        }
        String fullPath = StringUtils.concat(basePath, path.value());
        if (StringUtils.isEmpty(fullPath) || StringUtils.equals(fullPath, StringUtils.SLASH)) {
            return StringUtils.isEmpty(this.driveId) ? "root" : this.driveId;
        }

        List<String> pathList = StringUtils.split(fullPath, StringUtils.SLASH, false, true);

        String driveId = "";
        for (String subPath : pathList) {
            URI requestUri = queries.byName(subPath, driveId, false);
            String body = executeFilesQuery(requestUri);

            ObjectNode jsonRoot = JsonUtil.parseObjectNodeRequired(body);
            ArrayNode files = (ArrayNode) jsonRoot.get("files");

            if (files.isEmpty()) {
                return null;
            }

            JsonNode jsonLastItem = files.get(files.size() - 1);
            driveId = resolveGoogleDriveItemId(jsonLastItem);
            if (StringUtils.isEmpty(driveId)) {
                return null;
            }
        }

        return driveId;
    }

    private String findSharedWithMeIdByPath(String logicalPath) {
        String normalizedPath = StringUtils.normalizeAbsolutePath(logicalPath);
        String relativePath = normalizedPath.substring(SHARED_WITH_ME_DIRECTORY_PATH.length());
        List<String> pathList = StringUtils.split(relativePath, StringUtils.SLASH, false, true);
        if (pathList.isEmpty()) {
            return null;
        }

        String parentId = "";
        for (int i = 0; i < pathList.size(); i++) {
            String itemName = pathList.get(i);
            String body = executeFilesQuery(queries.byName(itemName, parentId, i == 0));
            ArrayNode files = (ArrayNode) JsonUtil.parseObjectNodeRequired(body).get("files");
            if (files.isEmpty()) {
                return null;
            }
            parentId = resolveGoogleDriveItemId(files.get(files.size() - 1));
        }
        return parentId;
    }

    private String resolveGoogleDriveItemId(JsonNode item) {
        if (item.has("shortcutDetails")) {
            return item.path("shortcutDetails").path("targetId").asText(null);
        }
        return item.path("id").asText(null);
    }

    public boolean isSharedWithMePath(StoragePath path) {
        if (!sharedWithMe) {
            return false;
        }
        String normalizedPath = StringUtils.normalizeAbsolutePath(path.value());
        return StringUtils.equals(normalizedPath, SHARED_WITH_ME_DIRECTORY_PATH)
                || normalizedPath.startsWith(SHARED_WITH_ME_DIRECTORY_PATH + StringUtils.SLASH);
    }

    private boolean isSharedWithMeRootPath(String path) {
        return sharedWithMe
                && StringUtils.equals(StringUtils.normalizeAbsolutePath(path), SHARED_WITH_ME_DIRECTORY_PATH);
    }

    private String executeFilesQuery(URI uri) {
        return client.get().uri(uri).retrieve().body(String.class);
    }

    @Override
    public List<Entry> list(StoragePath path, boolean foldersOnly) {
        boolean sharedRoot = isSharedWithMeRootPath(path.value());
        String folderId = sharedRoot ? null : requireId(path);
        List<Entry> result = new ArrayList<>();
        String pageToken = null;
        do {
            URI query = queries.children(folderId, pageToken, sharedRoot);
            ObjectNode page = JsonUtil.parseObjectNodeRequired(executeFilesQuery(query));
            for (JsonNode file : page.get("files")) {
                Entry entry = metadata(file, file.get("name").asText(), loadShortcutSize && !foldersOnly);
                if (!foldersOnly || entry.type() == FileTypeEnum.FOLDER) {
                    result.add(entry);
                }
            }
            pageToken = page.path("nextPageToken").asText(null);
        } while (StringUtils.isNotEmpty(pageToken));
        if (sharedWithMe && StringUtils.isRootPath(path.value())) {
            result.removeIf(item -> SHARED_WITH_ME_DIRECTORY_NAME.equals(item.name()));
            result.addFirst(sharedDirectory());
        }
        return result;
    }

    private Entry sharedDirectory() {
        return new Entry(SHARED_WITH_ME_DIRECTORY_NAME, FileTypeEnum.FOLDER, -1L, null);
    }

    @Override
    public Entry stat(StoragePath path) {
        if (isSharedWithMeRootPath(path.value())) {
            return sharedDirectory();
        }
        String id = findId(path);
        if (id == null) {
            return null;
        }
        String uri = DRIVE_FILE_URL + "/" + id + "?fields=id,name,mimeType,shortcutDetails,size,modifiedTime";
        String body;
        try {
            body = client.get().uri(uri).retrieve().body(String.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
        JsonNode file = JsonUtil.parseObjectNode(body);
        if (file == null) {
            return null;
        }
        String logicalName = FileUtils.getName(StringUtils.trimEndSlashes(path.value()));
        return metadata(file, logicalName.isEmpty() ? file.get("name").asText() : logicalName, loadShortcutSize);
    }

    private Entry metadata(JsonNode file, String name, boolean fetchSize) {
        String mimeType = file.get("mimeType").asText();
        String resourceId = file.path("id").asText(null);
        Long size = file.has("size") ? file.get("size").asLong() : null;
        if (SHORTCUT_MIME_TYPE.equals(mimeType)) {
            JsonNode shortcut = file.path("shortcutDetails");
            mimeType = shortcut.path("targetMimeType").asText(SHORTCUT_MIME_TYPE);
            resourceId = shortcut.path("targetId").asText(null);
            if (fetchSize && size == null && !mimeType.startsWith(GOOGLE_WORKSPACE_MIME_TYPE_PREFIX)) {
                size = getShortcutTargetSize(resourceId);
            }
        }
        FileTypeEnum type = FOLDER_MIME_TYPE.equals(mimeType) ? FileTypeEnum.FOLDER : FileTypeEnum.FILE;
        GoogleDriveExportFormat export = GoogleDriveExportFormat.forMimeType(mimeType);
        Instant modified = file.has("modifiedTime")
                ? Instant.parse(file.get("modifiedTime").asText()) : null;
        return new Entry(name, type, size == null ? -1L : size, modified,
                export == null ? null : export.filename(name), resourceId);
    }

    private Long getShortcutTargetSize(String targetId) {
        if (StringUtils.isEmpty(targetId)) {
            return null;
        }
        try {
            JsonNode target = getGoogleDriveFileMetadata(targetId);
            return target != null && target.has("size") ? target.get("size").asLong() : null;
        } catch (RestClientResponseException e) {
            log.warn("Google Drive 快捷方式目标元数据获取失败, targetId: {}, statusCode: {}",
                    LogSanitizer.sanitize(targetId), e.getStatusCode().value());
            return null;
        } catch (RestClientException e) {
            log.warn("Google Drive 快捷方式目标元数据获取失败, targetId: {}, message: {}",
                    LogSanitizer.sanitize(targetId), LogSanitizer.sanitize(e.getMessage()));
            return null;
        }
    }

    /**
     * 获取 Google Drive 文件元数据。快捷方式本身不包含目标文件大小，需使用 targetId 查询目标对象。
     *
     * @param   fileId
     *          Google Drive 文件 ID
     * @return  文件元数据
     */
    public JsonNode getGoogleDriveFileMetadata(String fileId) {
        String requestUrl = DRIVE_FILE_URL + StringUtils.SLASH + fileId
                + "?fields=id,name,mimeType,size&supportsAllDrives=true";
        String body = client.get()
                .uri(requestUrl)
                .retrieve()
                .body(String.class);
        return body == null ? null : JsonUtil.parseObjectNode(body);
    }

}