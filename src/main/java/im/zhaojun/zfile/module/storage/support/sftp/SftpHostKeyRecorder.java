package im.zhaojun.zfile.module.storage.support.sftp;

import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 把首次连接记录的 SFTP 主机密钥写入存储源参数。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class SftpHostKeyRecorder {

    public static final String PARAM_NAME = "hostKey";

    private static final String PARAM_TITLE = "主机密钥";

    private final StorageSourceConfigService storageSourceConfigService;

    public SftpHostKeyRecorder(StorageSourceConfigService storageSourceConfigService) {
        this.storageSourceConfigService = storageSourceConfigService;
    }

    /**
     * 记录主机密钥。连接测试、路径浏览等未保存的临时存储源（ID 为负数）不写入，保存后首次连接时再记录。
     *
     * <p>写入失败只记录日志：已建立的连接不受影响，内存中已按该密钥校验，下次初始化时重新记录。</p>
     *
     * @param   storageId
     *          存储源 ID
     * @param   hostKey
     *          {@link SftpHostKey#format()} 生成的记录
     */
    public void record(Integer storageId, String hostKey) {
        if (storageId == null || storageId <= 0) {
            return;
        }
        try {
            storageSourceConfigService.saveValue(storageId, StorageTypeEnum.SFTP, PARAM_NAME, PARAM_TITLE, hostKey);
        } catch (Exception e) {
            log.error("保存 SFTP 主机密钥失败, storageId: {}, hostKey: {}", storageId, hostKey, e);
        }
    }

}