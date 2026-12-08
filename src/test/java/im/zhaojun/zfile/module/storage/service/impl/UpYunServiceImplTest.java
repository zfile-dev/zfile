package im.zhaojun.zfile.module.storage.service.impl;

import com.UpYun;
import com.upyun.UpAPIException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.param.UpYunParam;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("又拍云存储服务")
class UpYunServiceImplTest {

    private UpYunServiceImpl service;

    private UpYun upYun;

    private StorageContextFlag.Scope storageRootScope;

    @BeforeEach
    void setUp() {
        UpYunParam param = new UpYunParam();
        ReflectionTestUtils.setField(param, "basePath", "/base");

        service = new UpYunServiceImpl();
        service.param = param;
        storageRootScope = StorageContextFlag.ROOT_IO.enter();

        upYun = mock(UpYun.class);
        ReflectionTestUtils.setField(service, "upYun", upYun);
    }

    @AfterEach
    void tearDown() {
        storageRootScope.close();
    }

    @Test
    @DisplayName("列出不存在的目录时转换为目录不存在业务异常")
    void fileList_folderNotFound_throwsFolderNotExist() throws Exception {
        when(upYun.readDirIter(anyString(), anyMap())).thenThrow(new UpAPIException(404, "Not Found"));

        assertThatThrownBy(() -> service.fileList("/new-folder"))
                .isInstanceOfSatisfying(BizException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode()));
    }

    @Test
    @DisplayName("列出目录的非 404 异常保留原异常")
    void fileList_forbidden_preservesUpstreamException() throws Exception {
        UpAPIException forbidden = new UpAPIException(403, "Forbidden");
        when(upYun.readDirIter(anyString(), anyMap())).thenThrow(forbidden);

        assertThatThrownBy(() -> service.fileList("/private"))
                .isSameAs(forbidden);
    }

}