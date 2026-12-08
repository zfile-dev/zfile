package im.zhaojun.zfile.module.user.model.result;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class UserEmailResult {

    private String email;

    private Boolean emailVerified;

    private String pendingEmail;

    private Boolean hasPassword;

}