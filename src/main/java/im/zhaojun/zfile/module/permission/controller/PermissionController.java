package im.zhaojun.zfile.module.permission.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.permission.model.result.SimplePermissionGroupResult;
import im.zhaojun.zfile.module.permission.model.result.SimplePermissionItemResult;
import im.zhaojun.zfile.module.permission.service.PermissionItemCustomizer;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.PermissionCategory;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;
import java.util.stream.Collectors;

@Tag(name = "权限模块")
@ApiSort(6)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/permission")
@RequiredArgsConstructor
public class PermissionController {

    /**
     * 未开启可执行内容在线预览时，追加在「上传可执行内容」说明后的提示.
     */
    static final String ACTIVE_CONTENT_PREVIEW_OFF_TIPS =
            "当前未开启可执行内容在线预览：经 ZFile 中转的下载中，HTML 会强制下载，SVG 只作为图片显示、不执行脚本。之后开启预览，已上传的此类文件会立即可执行。";

    /**
     * 已开启可执行内容在线预览时，追加在「上传可执行内容」说明后的提示.
     */
    static final String ACTIVE_CONTENT_PREVIEW_ON_TIPS =
            "当前已开启可执行内容在线预览：此类文件中的脚本可在本站域名下执行。";

    private final PermissionItemCustomizer permissionItemCustomizer;

    private final ActiveContentSecurityService activeContentSecurityService;

    /**
     * 获取权限列表（简化分组结构，不含风险级别信息）
     *
     * @return  简化权限分组列表
     */
    @Operation(summary = "获取权限列表（简化分组结构）")
    @GetMapping("listSimpleGrouped")
    public AjaxJson<List<SimplePermissionGroupResult>> listSimpleGrouped() {
        Map<PermissionCategory, List<FileOperatorTypeEnum>> grouped = listActiveGroupedPermissions();
        String activeContentTips = activeContentSecurityService.isActiveContentPreviewAllowed()
                ? ACTIVE_CONTENT_PREVIEW_ON_TIPS
                : ACTIVE_CONTENT_PREVIEW_OFF_TIPS;

        List<SimplePermissionGroupResult> result = grouped.entrySet().stream()
                .map(entry -> {
                    SimplePermissionGroupResult group = new SimplePermissionGroupResult();
                    group.setCategory(entry.getKey().name());
                    group.setLabel(entry.getKey().getLabel());
                    group.setOrder(entry.getKey().getOrder());
                    group.setPermissions(entry.getValue().stream()
                            .map(e -> toSimplePermissionItemResult(e, activeContentTips))
                            .collect(Collectors.toList()));
                    return group;
                })
                .sorted(Comparator.comparingInt(SimplePermissionGroupResult::getOrder))
                .collect(Collectors.toList());

        return AjaxJson.getSuccessData(result);
    }

    /**
     * 转换枚举为简化权限项结果
     *
     * @param   e
     *          权限枚举
     * @param   activeContentTips
     *          「上传可执行内容」追加的预览状态说明
     * @return  简化权限项结果
     */
    private SimplePermissionItemResult toSimplePermissionItemResult(FileOperatorTypeEnum e, String activeContentTips) {
        SimplePermissionItemResult item = new SimplePermissionItemResult();
        item.setValue(e.getValue());
        item.setName(e.getName());
        item.setTips(e == FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT
                ? e.getTips() + "。" + activeContentTips
                : e.getTips());
        item.setRequires(Arrays.asList(e.getRequires()));
        permissionItemCustomizer.customize(e, item);
        return item;
    }

    /**
     * 获取有效权限并按分组聚合（过滤已废弃权限）
     *
     * @return  按分组聚合的权限映射
     */
    private Map<PermissionCategory, List<FileOperatorTypeEnum>> listActiveGroupedPermissions() {
        return Arrays.stream(FileOperatorTypeEnum.values())
                .filter(e -> !e.isDeprecated())
                .collect(Collectors.groupingBy(FileOperatorTypeEnum::getCategory));
    }

}