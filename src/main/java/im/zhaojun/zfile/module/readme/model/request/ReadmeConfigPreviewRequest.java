package im.zhaojun.zfile.module.readme.model.request;

import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.model.request.FolderRulePreviewRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 目录文档规则效果预览请求.
 *
 * @author zhaojun
 */
@Getter
@Setter
@Schema(title = "目录文档规则效果预览请求")
public class ReadmeConfigPreviewRequest extends FolderRulePreviewRequest {

    @NotNull
    @Schema(title = "参与预览的规则, 可包含未保存的修改", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<ReadmeConfig> rules;

}