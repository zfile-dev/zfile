package im.zhaojun.zfile.module.registration.model.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Date;

@Data
public class GenerateInviteBatchRequest {

    @NotBlank
    @Size(max = 128)
    private String name;

    @Size(max = 500)
    private String remark;

    @NotNull
    @Min(1)
    @Max(1000)
    private Integer count;

    @NotNull
    @Min(1)
    @Max(100)
    private Integer maxUsesPerCode = 1;

    @Future
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date expiresAt;

}