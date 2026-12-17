package im.zhaojun.zfile.module.sso.model.response;

public record UserSsoProvider(Integer userId, String provider, String name, Boolean enabled, Integer ssoConfigId) {
}