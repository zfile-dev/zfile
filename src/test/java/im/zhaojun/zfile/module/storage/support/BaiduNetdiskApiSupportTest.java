package im.zhaojun.zfile.module.storage.support;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("百度网盘 API 响应处理")
class BaiduNetdiskApiSupportTest {

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    private ObjectNode responseWithErrno(int errno) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put("errno", errno);
        return response;
    }

    @Nested
    @DisplayName("errno 错误码翻译")
    class ErrnoTranslateTest {

        @Test
        @DisplayName("errno 为 0 时校验通过")
        void checkResponse_errnoZero_shouldPass() {
            assertDoesNotThrow(() -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(0)));
        }

        @ParameterizedTest
        @ValueSource(ints = {-9, 31066})
        @DisplayName("文件不存在类 errno 翻译为 NotFound")
        void checkResponse_notFoundErrno_shouldThrowNotFound(int errno) {
            NotFoundAccessException e = assertThrows(NotFoundAccessException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(errno)));
            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
        }

        @ParameterizedTest
        @ValueSource(ints = {-6, 31045})
        @DisplayName("令牌失效类 errno 提示重新授权")
        void checkResponse_tokenInvalidErrno_shouldThrowTokenInvalid(int errno) {
            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(errno)));
            assertEquals("百度网盘令牌无网盘授权(scope 仅 basic)或已失效 (errno: " + errno + ")"
                    + ". 可用 uinfo 接口自检, 并确认应用已在 pan.baidu.com/union 开通网盘文件接口权限、授权账号为开发者本人或已添加的测试用户, 然后重新授权",
                    e.getMessage());
        }

        @Test
        @DisplayName("errno 31034 提示命中频控")
        void checkResponse_errno31034_shouldThrowRateLimit() {
            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(31034)));
            assertEquals("百度网盘接口命中频控, 请降低请求频率后重试 (errno: 31034)", e.getMessage());
        }

        @ParameterizedTest
        @ValueSource(ints = {-8, 31061})
        @DisplayName("已存在类 errno 提示文件已存在")
        void checkResponse_alreadyExistsErrno_shouldThrowAlreadyExists(int errno) {
            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(errno)));
            assertEquals("百度网盘中文件或目录已存在 (errno: " + errno + ")", e.getMessage());
        }

        @Test
        @DisplayName("errno -10 提示容量不足")
        void checkResponse_errnoMinus10_shouldThrowQuotaExceeded() {
            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(-10)));
            assertEquals("百度网盘容量不足 (errno: -10)", e.getMessage());
        }

        @ParameterizedTest
        @ValueSource(ints = {20011, 20012})
        @DisplayName("应用未过审类 errno 提示受限")
        void checkResponse_appNotApproved_shouldThrowAuditLimit(int errno) {
            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(errno)));
            assertEquals("百度网盘应用未通过上线审核, 授权用户数或调用频率受限 (errno: " + errno + ")", e.getMessage());
        }

        @Test
        @DisplayName("errno 31064 提示上传路径越权")
        void checkResponse_errno31064_shouldThrowPathDenied() {
            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(responseWithErrno(31064)));
            assertEquals("百度网盘上传路径越权, 请使用 /apps/{应用名称} 目录或为应用申请更高权限 (errno: 31064)", e.getMessage());
        }

        @Test
        @DisplayName("未知 errno 抛系统异常并携带 errno 与 errmsg")
        void checkResponse_unknownErrno_shouldThrowSystemException() {
            ObjectNode response = responseWithErrno(999);
            response.put("errmsg", "some error");
            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskApiSupport.checkResponse(response));
            assertEquals("请求百度网盘接口失败, errno: 999, errmsg: some error", e.getMessage());
        }

    }

    @Nested
    @DisplayName("filemanager 逐文件结果校验")
    class FileManagerInfoTest {

        @Test
        @DisplayName("info 全部成功时校验通过")
        void checkFileManagerInfo_allSuccess_shouldPass() {
            ObjectNode response = responseWithErrno(0);
            ArrayNode info = response.putArray("info");
            info.addObject().put("errno", 0).put("path", "/a.txt");
            assertDoesNotThrow(() -> BaiduNetdiskApiSupport.checkFileManagerInfo(response));
        }

        @Test
        @DisplayName("外层 errno 为 0 但 info 内有失败条目时仍抛出")
        void checkFileManagerInfo_itemFailed_shouldThrow() {
            ObjectNode response = responseWithErrno(0);
            ArrayNode info = response.putArray("info");
            info.addObject().put("errno", 0).put("path", "/a.txt");
            info.addObject().put("errno", -9).put("path", "/missing.txt");
            NotFoundAccessException e = assertThrows(NotFoundAccessException.class,
                    () -> BaiduNetdiskApiSupport.checkFileManagerInfo(response));
            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
        }

        @Test
        @DisplayName("响应无 info 字段时校验通过")
        void checkFileManagerInfo_noInfo_shouldPass() {
            assertDoesNotThrow(() -> BaiduNetdiskApiSupport.checkFileManagerInfo(responseWithErrno(0)));
        }

    }

    @Nested
    @DisplayName("list 条目转换")
    class ListItemToFileItemTest {

        @Test
        @DisplayName("文件条目: 名称/大小/时间(秒转毫秒)/类型/路径正确")
        void listItemToFileItem_file() {
            ObjectNode item = objectMapper.createObjectNode();
            item.put("server_filename", "a.txt");
            item.put("isdir", 0);
            item.put("size", 123L);
            item.put("server_mtime", 1700000000L);
            item.put("fs_id", 770693330924692L);

            FileItemResult result = BaiduNetdiskApiSupport.listItemToFileItem(item, "/docs/");

            assertEquals("a.txt", result.getName());
            assertEquals(FileTypeEnum.FILE, result.getType());
            assertEquals(123L, result.getSize());
            assertEquals(new Date(1700000000000L), result.getTime());
            assertEquals("/docs/", result.getPath());
            assertNull(result.getUrl());
        }

        @Test
        @DisplayName("目录条目: 类型为文件夹且不设置大小")
        void listItemToFileItem_folder() {
            ObjectNode item = objectMapper.createObjectNode();
            item.put("server_filename", "docs");
            item.put("isdir", 1);
            item.put("size", 0L);

            FileItemResult result = BaiduNetdiskApiSupport.listItemToFileItem(item, "/");

            assertEquals("docs", result.getName());
            assertEquals(FileTypeEnum.FOLDER, result.getType());
            assertNull(result.getSize());
            assertNull(result.getTime());
            assertEquals("/", result.getPath());
        }

    }

}