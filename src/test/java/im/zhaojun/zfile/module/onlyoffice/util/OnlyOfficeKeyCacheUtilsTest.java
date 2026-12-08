package im.zhaojun.zfile.module.onlyoffice.util;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("OnlyOfficeKeyCacheUtils")
class OnlyOfficeKeyCacheUtilsTest {

    private static final String STORAGE_KEY = "onlyoffice-cache-test";

    private final List<String> createdKeys = new ArrayList<>();

    @AfterEach
    void tearDown() {
        createdKeys.forEach(OnlyOfficeKeyCacheUtils::removeByKey);
    }

    @Test
    @DisplayName("按文件夹清理时只移除同存储源下该文件夹本身及其下级路径")
    void removeByFolder_matchesFolderBoundaryAndStorage() {
        String folderKey = put(STORAGE_KEY, "/a/foo");
        String childKey = put(STORAGE_KEY, "/a/foo/x.docx");
        String siblingKey = put(STORAGE_KEY, "/a/foobar/y.docx");
        String otherStorageKey = put(STORAGE_KEY + "-other", "/a/foo/z.docx");

        List<OnlyOfficeFile> removed = OnlyOfficeKeyCacheUtils.removeByFolder(new OnlyOfficeFile(STORAGE_KEY, "/a/foo"));

        assertThat(removed).extracting(OnlyOfficeFile::getPathAndName)
                .containsExactlyInAnyOrder("/a/foo", "/a/foo/x.docx");
        assertThat(OnlyOfficeKeyCacheUtils.peekByKey(folderKey)).isNull();
        assertThat(OnlyOfficeKeyCacheUtils.peekByKey(childKey)).isNull();
        assertThat(OnlyOfficeKeyCacheUtils.peekByKey(siblingKey)).isNotNull();
        assertThat(OnlyOfficeKeyCacheUtils.peekByKey(otherStorageKey)).isNotNull();
    }

    @Test
    @DisplayName("文件锁被保存回调占用时，等待超时报文档正在保存，且不影响持锁方释放")
    void getKeyOrPutNew_lockHeldBySave_throwsSavingWithoutTouchingHolder() throws Exception {
        OnlyOfficeFile file = new OnlyOfficeFile(STORAGE_KEY, "/saving.docx");
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Throwable> holderError = new AtomicReference<>();
        Thread holder = new Thread(() -> {
            ReentrantLock lock = OnlyOfficeKeyCacheUtils.getLock(file);
            lock.lock();
            try {
                locked.countDown();
                release.await();
            } catch (Throwable e) {
                holderError.set(e);
            } finally {
                try {
                    lock.unlock();
                } catch (Throwable e) {
                    holderError.set(e);
                }
            }
        });
        holder.start();
        try {
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();

            BizException exception = assertThrows(BizException.class,
                    () -> OnlyOfficeKeyCacheUtils.getKeyOrPutNew(file, 50));

            assertThat(exception.getCode()).isEqualTo(ErrorCode.BIZ_ONLYOFFICE_DOCUMENT_SAVING.getCode());
        } finally {
            release.countDown();
            holder.join(TimeUnit.SECONDS.toMillis(5));
        }
        assertThat(holderError.get()).isNull();
        assertThat(OnlyOfficeKeyCacheUtils.getLock(file).isLocked()).isFalse();
    }

    @Test
    @DisplayName("只读打开不覆盖已有的可编辑映射")
    void getKeyOrPutNew_readOnlyOpen_keepsEditableMapping() {
        String key = put(new OnlyOfficeFile(STORAGE_KEY, "/shared.docx", "/shared.docx", "/", 1, true));

        String readOnlyKey = put(new OnlyOfficeFile(STORAGE_KEY, "/shared.docx", "/shared.docx", "/", 2, false));

        assertThat(readOnlyKey).isEqualTo(key);
        OnlyOfficeFile mapped = OnlyOfficeKeyCacheUtils.peekByKey(key);
        assertThat(mapped.isAllowEdit()).isTrue();
        assertThat(mapped.getUserId()).isEqualTo(1);
    }

    @Test
    @DisplayName("可编辑打开替换已有的只读映射")
    void getKeyOrPutNew_editableOpen_replacesReadOnlyMapping() {
        String key = put(new OnlyOfficeFile(STORAGE_KEY, "/viewed.docx", "/viewed.docx", "/", 2, false));

        put(new OnlyOfficeFile(STORAGE_KEY, "/viewed.docx", "/viewed.docx", "/", 1, true));

        OnlyOfficeFile mapped = OnlyOfficeKeyCacheUtils.peekByKey(key);
        assertThat(mapped.isAllowEdit()).isTrue();
        assertThat(mapped.getUserId()).isEqualTo(1);
    }

    @Test
    @DisplayName("同一文件始终得到同一把锁，不随其他文件取锁而被替换")
    void getLock_sameFile_returnsSameLockAfterManyOtherFiles() {
        OnlyOfficeFile file = new OnlyOfficeFile(STORAGE_KEY, "/stable.docx");
        ReentrantLock lock = OnlyOfficeKeyCacheUtils.getLock(file);

        for (int i = 0; i < 1000; i++) {
            OnlyOfficeKeyCacheUtils.getLock(new OnlyOfficeFile(STORAGE_KEY, "/other-" + i + ".docx"));
        }

        assertThat(OnlyOfficeKeyCacheUtils.getLock(new OnlyOfficeFile(STORAGE_KEY, "/stable.docx"))).isSameAs(lock);
    }

    private String put(OnlyOfficeFile file) {
        String key = OnlyOfficeKeyCacheUtils.getKeyOrPutNew(file, 1000);
        createdKeys.add(key);
        return key;
    }

    private String put(String storageKey, String pathAndName) {
        String key = OnlyOfficeKeyCacheUtils.getKeyOrPutNew(new OnlyOfficeFile(storageKey, pathAndName), 1000);
        createdKeys.add(key);
        return key;
    }

}