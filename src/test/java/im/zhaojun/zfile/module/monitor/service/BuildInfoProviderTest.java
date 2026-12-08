package im.zhaojun.zfile.module.monitor.service;

import im.zhaojun.zfile.module.monitor.model.result.BuildInfoResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@link BuildInfoProvider} 单元测试.
 *
 * <p>git-commit-id-maven-plugin 仅在存在 {@code .git} 目录时生成 {@code git.properties}，
 * 缺少该文件的环境（如源码包构建）跳过真实解析校验.
 *
 * <p>用例置于顶层（不用 {@code @Nested}）：surefire 以 {@code -Dtest=BuildInfoProviderTest}
 * 选择类时，JUnit5 @Nested 用例会被漏选导致 tests=0 的假通过，故扁平化保证真实执行.
 *
 * @author zhaojun
 */
@DisplayName("BuildInfoProvider 构建信息加载")
class BuildInfoProviderTest {

    @Test
    @DisplayName("git.properties 存在时 get 返回非空的提交号")
    void get_gitPropertiesPresent_parsesRealValues() {
        assumeTrue(new ClassPathResource("git.properties").exists(), "classpath 缺少 git.properties");

        BuildInfoProvider provider = new BuildInfoProvider();
        BuildInfoResult info = provider.get();

        assertNotNull(info);
        assertNotNull(info.getGitCommitId());
        assertFalse(info.getGitCommitId().isBlank());
    }

}