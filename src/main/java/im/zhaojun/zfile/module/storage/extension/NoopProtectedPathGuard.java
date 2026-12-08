package im.zhaojun.zfile.module.storage.extension;

import org.springframework.stereotype.Component;

/**
 * 没有受保护路径的默认实现，没有其他 {@link ProtectedPathGuard} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoopProtectedPathGuard implements ProtectedPathGuard {

    @Override
    public void checkMutablePath(String fullPath) {
    }

}