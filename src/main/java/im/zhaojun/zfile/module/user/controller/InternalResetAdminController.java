package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.cli.ResetAdminEndpointWriter;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.request.InternalResetAdminRequest;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;

/**
 * 供本机 CLI 重置管理员。校验 TCP 对端为回环地址及一次性令牌，不使用转发头判断来源；令牌入口文件位于程序目录。
 *
 * @author zhaojun
 */
@Slf4j
@RestController
@RequestMapping("/internal")
@Hidden
public class InternalResetAdminController {

    @Resource
    private UserCommandService userCommandService;

    @Resource
    private ResetAdminEndpointWriter resetAdminEndpointWriter;

    /**
     * 救援重置管理员登录信息。
     *
     * @param   request
     *          重置请求（token / 用户名 / 密码）
     *
     * @param   httpRequest
     *          HTTP 请求，用于取回环地址
     *
     * @return  重置结果
     */
    @PostMapping("/reset-admin")
    public AjaxJson<Void> resetAdmin(@RequestBody InternalResetAdminRequest request, HttpServletRequest httpRequest) {
        // 闸一：仅允许本机回环地址访问
        String remoteAddr = httpRequest.getRemoteAddr();
        if (!isLoopbackAddress(remoteAddr)) {
            log.warn("拒绝非本机来源的管理员重置请求, remoteAddr={}", remoteAddr);
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "拒绝访问：仅允许本机回环地址执行管理员重置");
        }

        // 闸二：校验一次性 token
        if (!resetAdminEndpointWriter.verifyToken(request.getToken())) {
            log.warn("管理员重置请求 token 校验失败, remoteAddr={}", remoteAddr);
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "重置令牌无效或已过期，请确认使用最新启动生成的入口文件");
        }

        if (StringUtils.isBlank(request.getUsername()) || StringUtils.isBlank(request.getPassword())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "用户名和密码不能为空");
        }

        // 数据库重置成功提交后再退出旧会话，写入失败时保留现有登录状态。
        userCommandService.rescueResetAdmin(request.getUsername(), PasswordVerifyUtils.hash(request.getPassword()));
        StpUtil.logout(UserConstant.ADMIN_ID);

        log.info("管理员登录信息已通过本地 CLI 重置, username={}", request.getUsername());
        return AjaxJson.getSuccess("重置成功");
    }

    /**
     * 判断远端地址是否为本机回环地址。
     *
     * @param   addr
     *          远端地址
     *
     * @return  是否为回环地址
     */
    private boolean isLoopbackAddress(String addr) {
        if (StringUtils.isBlank(addr)) {
            return false;
        }
        try {
            return InetAddress.getByName(addr).isLoopbackAddress();
        } catch (Exception e) {
            return false;
        }
    }

}