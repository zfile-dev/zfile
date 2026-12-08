package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.link.event.DeleteExpireLinkEvent;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link ShortLinkCommandService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShortLinkCommandService 单元测试")
class ShortLinkCommandServiceTest {

    @Mock
    private ShortLinkMapper shortLinkMapper;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private ShortLinkCommandService shortLinkCommandService;

    @Nested
    @DisplayName("removeByUserId")
    class RemoveByUserIdTest {

        @Test
        @DisplayName("删除非本人短链时应抛出业务异常")
        void removeByUserId_notOwner_shouldThrowBizException() {
            ShortLink shortLink = new ShortLink();
            shortLink.setId(1);
            shortLink.setShortKey("abc123");
            shortLink.setUserId(100);
            when(shortLinkMapper.selectById(1)).thenReturn(shortLink);

            BizException exception = assertThrows(BizException.class,
                    () -> shortLinkCommandService.removeByUserId(1, 200));

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION.getCode(), exception.getCode());
            verify(shortLinkMapper, never()).deleteById(1);
        }

    }

    @Nested
    @DisplayName("deleteExpireLink")
    class DeleteExpireLinkTest {

        @Test
        @DisplayName("删除过期短链时应发布删除过期事件")
        void deleteExpireLink_shouldPublishDeleteExpireEvent() {
            when(shortLinkMapper.deleteExpireLink()).thenReturn(2);

            shortLinkCommandService.deleteExpireLink();

            ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
            verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
            assertInstanceOf(DeleteExpireLinkEvent.class, eventCaptor.getValue());
        }

    }

    @Nested
    @DisplayName("删除分支")
    class DeleteBranchTest {

        private static ShortLink link(int id, String key, Integer userId) {
            ShortLink link = new ShortLink();
            link.setId(id);
            link.setShortKey(key);
            link.setUserId(userId);
            return link;
        }

        @Test
        @DisplayName("删除过期短链时审计记录删除条数")
        void deleteExpireLink_shouldAuditCount() {
            when(shortLinkMapper.deleteExpireLink()).thenReturn(5);

            shortLinkCommandService.deleteExpireLink();

            verify(auditLogService).success(AuditLogActionEnum.LINK_BATCH_DELETE, "LINK", null, null,
                    "管理员清理全站过期直/短链 5 条");
        }

        @ParameterizedTest
        @CsvSource(value = {"null,7", "1,2", "1,null"}, nullValues = "null")
        @DisplayName("短链 ID 为空或用户为空、匿名时拒绝删除，不访问数据库")
        void removeByUserId_illegalCaller_shouldReject(Integer id, Integer userId) {
            BizException ex = assertThrows(BizException.class, () -> shortLinkCommandService.removeByUserId(id, userId));

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION.getCode(), ex.getCode());
            verifyNoInteractions(shortLinkMapper, auditLogService);
        }

        @Test
        @DisplayName("短链不存在时返回未找到")
        void removeByUserId_missing_shouldThrowNotFound() {
            when(shortLinkMapper.selectById(1)).thenReturn(null);

            BizException ex = assertThrows(BizException.class, () -> shortLinkCommandService.removeByUserId(1, 7));

            assertEquals(ErrorCode.BIZ_SHORT_LINK_NOT_FOUND.getCode(), ex.getCode());
            verify(shortLinkMapper, never()).deleteById(any(Integer.class));
        }

        @Test
        @DisplayName("匿名创建的短链（无创建者）不能被登录用户删除")
        void removeByUserId_noOwner_shouldReject() {
            when(shortLinkMapper.selectById(1)).thenReturn(link(1, "abc123", null));

            assertThrows(BizException.class, () -> shortLinkCommandService.removeByUserId(1, 7));

            verify(shortLinkMapper, never()).deleteById(any(Integer.class));
        }

        @Test
        @DisplayName("本人短链删除成功并审计")
        void removeByUserId_owner_shouldDeleteAndAudit() {
            when(shortLinkMapper.selectById(1)).thenReturn(link(1, "abc123", 7));

            shortLinkCommandService.removeByUserId(1, 7);

            verify(shortLinkMapper).deleteById(1);
            verify(auditLogService).success(AuditLogActionEnum.LINK_DELETE, "LINK", 1, "abc123", "删除用户短链");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = {2})
        @DisplayName("匿名用户清理过期短链直接返回 0，不删除也不审计")
        void deleteExpiredLinksByUserId_anonymous_shouldDoNothing(Integer userId) {
            assertEquals(0, shortLinkCommandService.deleteExpiredLinksByUserId(userId));

            verifyNoInteractions(shortLinkMapper, auditLogService);
        }

        @Test
        @DisplayName("清理指定用户的过期短链并审计删除条数")
        void deleteExpiredLinksByUserId_shouldDeleteAndAudit() {
            when(shortLinkMapper.delete(any(Wrapper.class))).thenReturn(3);

            assertEquals(3, shortLinkCommandService.deleteExpiredLinksByUserId(7));

            verify(auditLogService).success(AuditLogActionEnum.LINK_BATCH_DELETE, "LINK", null, null,
                    "清理用户 7 的过期直/短链 3 条");
        }

        @Test
        @DisplayName("按 ID 删除时审计带上短链 key")
        void removeById_shouldAuditShortKey() {
            when(shortLinkMapper.selectById(4)).thenReturn(link(4, "key444", 7));

            shortLinkCommandService.removeById(4);

            verify(shortLinkMapper).deleteById(4);
            verify(auditLogService).success(AuditLogActionEnum.LINK_DELETE, "LINK", 4, "key444", "删除直/短链");
        }

        @Test
        @DisplayName("按 ID 删除不存在的短链时仍审计，资源名称为空")
        void removeById_missing_shouldAuditWithoutName() {
            when(shortLinkMapper.selectById(4)).thenReturn(null);

            shortLinkCommandService.removeById(4);

            verify(shortLinkMapper).deleteById(4);
            verify(auditLogService).success(AuditLogActionEnum.LINK_DELETE, "LINK", 4, null, "删除直/短链");
        }

        @Test
        @DisplayName("批量删除审计删除的条数")
        void removeBatchByIds_shouldAuditSize() {
            shortLinkCommandService.removeBatchByIds(List.of(1, 2, 3));

            verify(shortLinkMapper).deleteByIds(List.of(1, 2, 3));
            verify(auditLogService).success(AuditLogActionEnum.LINK_BATCH_DELETE, "LINK", null, null, "批量删除直/短链 3 条");
        }

    }

}