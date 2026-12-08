package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.module.onlyoffice.util.OnlyOfficeKeyCacheUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * OnlyOffice 配置生成服务。
 *
 * @author zhaojun
 */
@Service
public class OnlyOfficeConfigService {

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 生成 OnlyOffice 预览配置。
     *
     * @param   fileItemResult
     *          文件信息
     *
     * @param   onlyOfficeFile
     *          OnlyOffice 文件缓存信息
     *
     * @param   allowEdit
     *          是否允许编辑
     *
     * @param   hasDownloadPermission
     *          是否允许下载和打印
     *
     * @param   allowHistory
     *          是否允许使用文档历史（控制编辑器原生「版本历史」入口是否显示）。
     *          分享页传 false；允许编辑且历史功能已开启时传 true
     *
     * @return  OnlyOffice 预览配置
     */
    public ObjectNode createConfig(FileItemResult fileItemResult,
                                   OnlyOfficeFile onlyOfficeFile,
                                   boolean allowEdit,
                                   boolean hasDownloadPermission,
                                   boolean allowHistory) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String onlyOfficeSecret = systemConfig.getOnlyOfficeSecret();
        boolean effectiveAllowEdit = allowEdit && StringUtils.isNotEmpty(onlyOfficeSecret);
        boolean effectiveAllowHistory = allowHistory && effectiveAllowEdit;
        onlyOfficeFile.setAllowEdit(effectiveAllowEdit);
        String key = OnlyOfficeKeyCacheUtils.getKeyOrPutNew(onlyOfficeFile, 3000);
        return createOnlyOfficePayload(fileItemResult, key, effectiveAllowEdit, hasDownloadPermission, effectiveAllowHistory, systemConfig);
    }

    private ObjectNode createOnlyOfficePayload(FileItemResult fileItemResult,
                                               String key,
                                               boolean allowEdit,
                                               boolean hasDownloadPermission,
                                               boolean allowHistory,
                                               SystemConfigDTO systemConfig) {
        ObjectNode jsonObject = JsonUtil.createObject();
        jsonObject.put("width", "100%");
        jsonObject.put("height", "100%");

        ObjectNode permissions = JsonUtil.createObject();
        permissions.put("edit", allowEdit);
        permissions.put("download", hasDownloadPermission);
        permissions.put("print", hasDownloadPermission);
        // 历史权限必须在签发 JWT 前写入配置，参与签名。
        permissions.put("history", allowHistory);

        ObjectNode document = JsonUtil.createObject();
        document.put("fileType", FileUtils.getExtension(fileItemResult.getName()));
        document.put("key", key);
        document.set("permissions", permissions);
        document.put("title", fileItemResult.getName());
        document.put("url", fileItemResult.getUrl());
        document.put("lang", "zh-CN");
        jsonObject.set("document", document);

        User currentUser = ZFileAuthUtil.getCurrentUser();

        String onlyOfficeSecret = systemConfig.getOnlyOfficeSecret();

        ObjectNode user = JsonUtil.createObject();
        user.put("id", currentUser.getId());
        user.put("name", StringUtils.firstNonNull(currentUser.getNickname(), currentUser.getUsername()));

        ObjectNode editorConfig = JsonUtil.createObject();
        editorConfig.put("callbackUrl", StringUtils.concat(systemConfigService.getAxiosFromDomainOrSetting(), "/onlyOffice/callback"));
        editorConfig.put("lang", "zh-CN");
        editorConfig.set("user", user);
        jsonObject.set("editorConfig", editorConfig);

        appendToken(jsonObject, onlyOfficeSecret);
        return jsonObject;
    }

    /**
     * 配置 Secret 时用它对载荷签发 JWT 并写入 token 字段，未配置时不写入。签名覆盖调用时载荷中的全部字段，
     * 因此须在其他字段填充完成后调用。
     *
     * @param   payload
     *          已组装完成的编辑器配置或历史详情
     * @param   onlyOfficeSecret
     *          OnlyOffice JWT Secret，可为空
     */
    public static void appendToken(ObjectNode payload, String onlyOfficeSecret) {
        if (StringUtils.isEmpty(onlyOfficeSecret)) {
            return;
        }
        String token = JWTUtil.createToken(JsonUtil.convertValue(payload, Map.class), onlyOfficeSecret.getBytes(StandardCharsets.UTF_8));
        payload.put("token", token);
    }

}