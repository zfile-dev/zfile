package im.zhaojun.zfile.module.storage.model.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class OAuth2AuthorizeRequest {

    @NotBlank(message = "存储源类型不能为空")
    private String type;

    private String clientId;

    private String clientSecret;

    private String redirectUri;

}