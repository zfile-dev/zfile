package im.zhaojun.zfile.module.user.model.result;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class PasswordResetConfigResult {

    private Boolean enabled;

    private Boolean mailConfigured;

}