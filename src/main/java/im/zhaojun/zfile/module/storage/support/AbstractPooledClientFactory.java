package im.zhaojun.zfile.module.storage.support;

import cn.hutool.extra.ftp.AbstractFtp;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.pool2.BasePooledObjectFactory;
import org.apache.commons.pool2.PooledObject;
import org.apache.commons.pool2.impl.DefaultPooledObject;

/**
 * FTP/SFTP 连接池工厂的公共部分：以 pwd 是否成功判定连接可用，销毁时关闭连接。
 *
 * @author zhaojun
 */
@Slf4j
public abstract class AbstractPooledClientFactory<T extends AbstractFtp> extends BasePooledObjectFactory<T> {

    @Override
    public PooledObject<T> wrap(T client) {
        return new DefaultPooledObject<>(client);
    }

    @Override
    public boolean validateObject(PooledObject<T> p) {
        String pwd = null;
        try {
            pwd = p.getObject().pwd();
        } catch (Exception e) {
            // pwd 失败即视为连接不可用，由连接池丢弃后重建
        }
        boolean isValid = pwd != null;
        if (log.isDebugEnabled()) {
            log.debug("Validating object: {} isValid: {}", p.getObject(), isValid);
        }
        return isValid;
    }

    @Override
    public void destroyObject(PooledObject<T> p) throws Exception {
        p.getObject().close();
        if (log.isDebugEnabled()) {
            log.debug("Destroying object: {}", p.getObject());
        }
    }

}