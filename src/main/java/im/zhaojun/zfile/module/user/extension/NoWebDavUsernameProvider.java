package im.zhaojun.zfile.module.user.extension;

import org.springframework.stereotype.Component;

@Component
public class NoWebDavUsernameProvider implements WebDavUsernameProvider {

    @Override
    public String getUsername() {
        return null;
    }

}