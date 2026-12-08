package im.zhaojun.zfile.module.user.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RequestPasswordResetRequest {

    @NotBlank
    @Size(max = 320)
    private String identifier;

    @Size(max = 32)
    private String entry;

}