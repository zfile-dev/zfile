package im.zhaojun.zfile.module.storage.support.sftp;

import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("SFTP 主机密钥写入")
class SftpHostKeyRecorderTest {

    private static final String ENTRY = "[nas.local]:22 ssh-ed25519 SHA256:abc";

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    @Test
    @DisplayName("已保存的存储源写入 hostKey 参数")
    void record_savedStorage_writesParam() {
        new SftpHostKeyRecorder(storageSourceConfigService).record(7, ENTRY);

        verify(storageSourceConfigService).saveValue(7, StorageTypeEnum.SFTP, "hostKey", "主机密钥", ENTRY);
    }

    @ParameterizedTest(name = "storageId={0}")
    @ValueSource(ints = {0, -3})
    @DisplayName("临时存储源不写入")
    void record_tempStorage_skips(int storageId) {
        new SftpHostKeyRecorder(storageSourceConfigService).record(storageId, ENTRY);

        verifyNoInteractions(storageSourceConfigService);
    }

    @Test
    @DisplayName("写入失败不影响已建立的连接")
    void record_saveFails_doesNotThrow() {
        doThrow(new IllegalStateException("database is locked"))
                .when(storageSourceConfigService).saveValue(7, StorageTypeEnum.SFTP, "hostKey", "主机密钥", ENTRY);

        assertDoesNotThrow(() -> new SftpHostKeyRecorder(storageSourceConfigService).record(7, ENTRY));
    }

}