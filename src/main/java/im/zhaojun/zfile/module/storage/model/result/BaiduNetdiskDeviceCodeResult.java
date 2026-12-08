package im.zhaojun.zfile.module.storage.model.result;

import lombok.Data;

/**
 * 百度网盘设备码授权 - 获取设备码结果.
 *
 * @author zhaojun
 */
@Data
public class BaiduNetdiskDeviceCodeResult {

    /**
     * 设备码, 用于轮询换取令牌, 有效期 expiresIn 秒
     */
    private String deviceCode;

    /**
     * 用户码, 用户在 verificationUrl 页面输入以完成授权
     */
    private String userCode;

    /**
     * 用户输码授权页面地址
     */
    private String verificationUrl;

    /**
     * 授权二维码图片地址
     */
    private String qrcodeUrl;

    /**
     * 设备码有效期(秒)
     */
    private Integer expiresIn;

    /**
     * 轮询间隔下限(秒)
     */
    private Integer interval;

}