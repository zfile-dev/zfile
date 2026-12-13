package im.zhaojun.zfile.module.config.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
public class LinkExpireDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String OPTIONS_EXAMPLE = "[{\"value\":1,\"unit\":\"d\",\"seconds\":86400},"
            + "{\"value\":1,\"unit\":\"forever\",\"seconds\":-1}]";

    private Integer value;

    private String unit;

    @Schema(title = "有效期（秒）", description = "设置时必填，正整数表示有效时长，-1 表示永久")
    private Long seconds;

}