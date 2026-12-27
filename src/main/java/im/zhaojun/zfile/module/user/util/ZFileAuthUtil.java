package im.zhaojun.zfile.module.user.util;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.user.extension.WebDavUsernameProvider;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.service.UserQueryService;

/**
 * 登录认证工具类
 *
 * @author zhaojun
 */
public class ZFileAuthUtil {

    private static UserQueryService userQueryService;

    /**
     * 获取当前用户。身份依次取自后台任务上下文、OnlyOffice 回调上下文、分享者、WebDAV Basic 认证，
     * 都没有时取登录会话用户，未登录为匿名用户。
     *
     * @return  当前用户
     */
    public static User getCurrentUser() {
        Integer executionUserId = UserExecutionContext.getUserId();
        if (executionUserId != null && !(ShareAccessContext.isShareAccess()
                && im.zhaojun.zfile.module.mcp.McpExecutionContext.current() != null)) {
            return userQueryService().getById(executionUserId);
        }

        if (OnlyOfficeCallbackContext.isCallbackContext()) {
            Integer userId = OnlyOfficeCallbackContext.getUserId();
            return userQueryService().getById(userId);
        }

        if (ShareAccessContext.isShareAccess()) {
            Integer shareUserId = ShareAccessContext.getShareUserId();
            return userQueryService().getById(shareUserId);
        }

        String webdavUsername = getWebDavUsername();
        if (webdavUsername != null) {
            return getByUsername(webdavUsername);
        }

        return userQueryService().getById(StpUtil.getLoginId(UserConstant.ANONYMOUS_ID));
    }

    /**
     * 获取当前用户 ID，身份解析顺序同 {@link #getCurrentUser()}。
     *
     * @return  当前用户 ID
     */
    public static Integer getCurrentUserId() {
        Integer executionUserId = UserExecutionContext.getUserId();
        if (executionUserId != null && !(ShareAccessContext.isShareAccess()
                && im.zhaojun.zfile.module.mcp.McpExecutionContext.current() != null)) {
            return executionUserId;
        }

        if (OnlyOfficeCallbackContext.isCallbackContext()) {
            return OnlyOfficeCallbackContext.getUserId();
        }

        if (ShareAccessContext.isShareAccess()) {
            return ShareAccessContext.getShareUserId();
        }

        String webdavUsername = getWebDavUsername();
        if (webdavUsername != null) {
            User byUsername = getByUsername(webdavUsername);
            if (byUsername != null) {
                return byUsername.getId();
            }
        }

        try {
            return StpUtil.getLoginId(UserConstant.ANONYMOUS_ID);
        } catch (Exception e) {
            return UserConstant.ANONYMOUS_ID;
        }
    }

    private static User getByUsername(String username) {
        Integer userId = userQueryService().getIdByUsername(username);
        return userId == null ? null : userQueryService().getById(userId);
    }

    private static UserQueryService userQueryService() {
        if (userQueryService == null) {
            userQueryService = SpringUtil.getBean(UserQueryService.class);
        }
        return userQueryService;
    }

    private static String getWebDavUsername() {
        var context = SpringUtil.getApplicationContext();
        if (context == null) {
            return null;
        }
        WebDavUsernameProvider provider = context.getBeanProvider(WebDavUsernameProvider.class).getIfAvailable();
        return provider == null ? null : provider.getUsername();
    }

}