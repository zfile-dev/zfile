package im.zhaojun.zfile.module.storage.model.request.operator;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "批量上传冲突预检请求")
public class UploadConflictCheckRequest {

    @Schema(title = "存储源 key", requiredMode = Schema.RequiredMode.REQUIRED, example = "local")
    @NotBlank(message = "存储源 key 不能为空")
    private String storageKey;

    @Schema(title = "默认目录密码")
    private String password;

    @Schema(title = "按目录路径传入的密码, key 为目录路径")
    private Map<String, String> pathPasswordMap;

    @Valid
    @NotEmpty(message = "预检文件列表不能为空")
    private List<Item> items;

    /**
     * 单个预检条目.
     */
    @Data
    @Schema(description = "上传冲突预检条目")
    public static class Item {

        @Schema(title = "前端关联 id, 原样回传以匹配请求与响应条目")
        private String id;

        @Schema(title = "上传目录", example = "/docs/")
        private String path = "/";

        @Schema(title = "文件名", requiredMode = Schema.RequiredMode.REQUIRED, example = "a.txt")
        @NotBlank(message = "上传文件名不能为空")
        @Pattern(regexp = "^[^/\\\\]+$", message = "上传文件名不能包含路径分隔符")
        private String name;

        @Schema(title = "文件大小", example = "1024")
        private Long size;

        @Schema(title = "条目类型")
        private FileTypeEnum type;

    }

}