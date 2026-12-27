package im.zhaojun.zfile.module.permission.service;

import im.zhaojun.zfile.module.permission.model.result.SimplePermissionGroupResult;
import im.zhaojun.zfile.module.permission.model.result.SimplePermissionItemResult;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PermissionCatalogService {

    private static final List<FileOperatorTypeEnum> ACTIVE = Arrays.stream(FileOperatorTypeEnum.values())
            .filter(item -> !item.isDeprecated()).toList();

    public static final Set<String> ACTIVE_PERMISSIONS = ACTIVE.stream()
            .map(FileOperatorTypeEnum::getValue).collect(Collectors.toUnmodifiableSet());

    private static final String ACTIVE_CONTENT_PREVIEW_OFF_TIPS =
            "当前未开启可执行内容在线预览：经 ZFile 中转的下载中，HTML 会强制下载，SVG 只作为图片显示、不执行脚本。之后开启预览，已上传的此类文件会立即可执行。";

    private static final String ACTIVE_CONTENT_PREVIEW_ON_TIPS =
            "当前已开启可执行内容在线预览：此类文件中的脚本可在本站域名下执行。";

    private final PermissionItemCustomizer permissionItemCustomizer;

    private final ActiveContentSecurityService activeContentSecurityService;

    public List<SimplePermissionGroupResult> listSimpleGrouped() {
        var grouped = ACTIVE.stream().collect(Collectors.groupingBy(FileOperatorTypeEnum::getCategory));
        String activeContentTips = activeContentSecurityService.isActiveContentPreviewAllowed()
                ? ACTIVE_CONTENT_PREVIEW_ON_TIPS
                : ACTIVE_CONTENT_PREVIEW_OFF_TIPS;

        return grouped.entrySet().stream()
                .map(entry -> {
                    SimplePermissionGroupResult group = new SimplePermissionGroupResult();
                    group.setCategory(entry.getKey().name());
                    group.setLabel(entry.getKey().getLabel());
                    group.setOrder(entry.getKey().getOrder());
                    group.setPermissions(entry.getValue().stream()
                            .map(e -> toSimplePermissionItemResult(e, activeContentTips))
                            .toList());
                    return group;
                })
                .sorted(Comparator.comparingInt(SimplePermissionGroupResult::getOrder))
                .toList();
    }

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

}