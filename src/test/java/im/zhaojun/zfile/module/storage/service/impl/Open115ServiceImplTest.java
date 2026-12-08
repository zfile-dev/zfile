package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("115 存储 Service 测试")
class Open115ServiceImplTest {

    @Test
    @DisplayName("复制文件指定不同名称时抛出不支持异常")
    void copyFile_differentTargetName_shouldThrowUnsupportedException() {
        Open115ServiceImpl service = new Open115ServiceImpl();

        BizException exception = assertThrows(BizException.class, () ->
                service.copyFile("/docs", "a.txt", "/archive", "b.txt"));

        assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), exception.getCode());
        assertEquals("115 网盘开放平台不支持在复制时指定新名称", exception.getMessage());
    }

    @Test
    @DisplayName("复制文件夹指定不同名称时抛出不支持异常")
    void copyFolder_differentTargetName_shouldThrowUnsupportedException() {
        Open115ServiceImpl service = new Open115ServiceImpl();

        BizException exception = assertThrows(BizException.class, () ->
                service.copyFolder("/", "docs", "/archive", "new_docs"));

        assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), exception.getCode());
        assertEquals("115 网盘开放平台不支持在复制时指定新名称", exception.getMessage());
    }

}