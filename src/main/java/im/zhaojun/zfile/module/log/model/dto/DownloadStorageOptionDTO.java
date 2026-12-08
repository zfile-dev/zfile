package im.zhaojun.zfile.module.log.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 下载日志存储源筛选选项 DTO
 *
 * <p>下拉选项来源于下载日志表内出现过的存储源，包含已删除的存储源。</p>
 *
 * @author zhaojun
 */
@Data
public class DownloadStorageOptionDTO {

    @Schema(title = "存储源 Key")
    private String storageKey;

    @Schema(title = "存储源名称", description = "存储源已删除且无快照时为空，由展示层兜底")
    private String storageName;

}