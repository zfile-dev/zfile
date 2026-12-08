package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BrowseContextRunner} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("BrowseContextRunner 单元测试")
class BrowseContextRunnerTest {

    private final BrowseContextRunner browseContextRunner = new BrowseContextRunner();

    @Nested
    @DisplayName("run")
    class RunTest {

        @Test
        @DisplayName("分享场景执行完成后应清理上下文")
        void run_shareScene_clearContextAfterDone() throws Exception {
            BrowseSceneResolved resolved = BrowseSceneResolved.builder()
                    .sceneType(BrowseSceneTypeEnum.SHARE)
                    .storageKey("share-storage")
                    .scope(BrowseScope.builder()
                            .shareKey("share-key")
                            .shareBasePath("/share/")
                            .shareUserId(7)
                            .build())
                    .build();

            String result = browseContextRunner.run(resolved, () -> {
                assertTrue(ShareAccessContext.isShareAccess());
                assertEquals("share-key", ShareAccessContext.getShareKey());
                assertEquals("/share/", ShareAccessContext.getShareBasePath());
                assertEquals(7, ShareAccessContext.getShareUserId());
                return "done";
            });

            assertEquals("done", result);
            assertFalse(ShareAccessContext.isShareAccess());
        }

        @Test
        @DisplayName("分享场景执行异常后仍应清理上下文")
        void run_shareSceneException_clearContextAfterThrow() {
            BrowseSceneResolved resolved = BrowseSceneResolved.builder()
                    .sceneType(BrowseSceneTypeEnum.SHARE)
                    .storageKey("share-storage")
                    .scope(BrowseScope.builder()
                            .shareKey("share-key")
                            .shareBasePath("/share/")
                            .shareUserId(7)
                            .build())
                    .build();

            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> browseContextRunner.run(resolved, () -> {
                        assertTrue(ShareAccessContext.isShareAccess());
                        throw new IllegalStateException("boom");
                    }));

            assertEquals("boom", exception.getMessage());
            assertFalse(ShareAccessContext.isShareAccess());
        }

    }

}