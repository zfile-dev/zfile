package im.zhaojun.zfile.module.storage.model.request;

import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "存储源临时路径浏览请求")
public class BrowseStoragePathRequest {

    @Schema(title = "存储源类型", example = "ftp")
    private StorageTypeEnum type;

    @Schema(title = "存储源所有参数")
    private StorageSourceAllParamDTO storageSourceAllParam;

    @Schema(title = "要浏览的路径，本地存储使用服务器绝对路径；不传或为空表示根入口，Windows 本地存储列出盘符", example = "/")
    private String path;

}