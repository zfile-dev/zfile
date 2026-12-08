package im.zhaojun.zfile.module.user.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class EmailLoginRequest extends LoginVerificationRequest {

    @NotBlank
    @Pattern(regexp = "[0-9]{6}", message = "请输入六位邮箱验证码")
    private String code;

}