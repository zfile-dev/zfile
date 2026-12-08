package im.zhaojun.zfile.module.registration.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteBatchMapper;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteCodeMapper;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteUsageMapper;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteBatch;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteCode;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteUsage;
import im.zhaojun.zfile.module.registration.model.request.GenerateInviteBatchRequest;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteCodeResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteUsageResult;
import im.zhaojun.zfile.module.registration.model.result.GenerateInviteBatchResult;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import cn.hutool.crypto.SecureUtil;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.times;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegistrationInviteService 单元测试")
class RegistrationInviteServiceTest {

    /**
     * 初始化纯 Mockito 测试中 LambdaQueryWrapper 解析列名所需的实体元数据。
     */
    @BeforeAll
    static void initLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, RegistrationInviteCode.class);
        TableInfoHelper.initTableInfo(assistant, RegistrationInviteUsage.class);
    }

    @Mock
    private RegistrationInviteBatchMapper registrationInviteBatchMapper;

    @Mock
    private RegistrationInviteCodeMapper registrationInviteCodeMapper;

    @Mock
    private RegistrationInviteUsageMapper registrationInviteUsageMapper;

    @Mock
    private UserMapper userMapper;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private RegistrationInviteService registrationInviteService;

    @Nested
    @DisplayName("generateBatch")
    class GenerateBatchTest {

        @Test
        @DisplayName("保存时不修正批次名称")
        void generateBatch_nameWithSpaces_preservesOriginalValue() {
            GenerateInviteBatchRequest request = new GenerateInviteBatchRequest();
            request.setName(" 测试批次 ");
            request.setCount(1);
            request.setMaxUsesPerCode(1);

            GenerateInviteBatchResult result = registrationInviteService.generateBatch(request, 1);

            ArgumentCaptor<RegistrationInviteBatch> captor = ArgumentCaptor.forClass(RegistrationInviteBatch.class);
            verify(registrationInviteBatchMapper).insert(captor.capture());
            assertEquals(" 测试批次 ", captor.getValue().getName());
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.INVITE_BATCH_CREATE), eq("INVITE_BATCH"),
                    eq(captor.getValue().getId()), eq(" 测试批次 "), eq("生成邀请码批次"), detailCaptor.capture());
            assertEquals(1, result.getCodes().size());
            assertFalse(detailCaptor.getValue().toString().contains(result.getCodes().getFirst()));
        }

    }

    @Nested
    @DisplayName("listCodes")
    class ListCodesTest {

        @Test
        @DisplayName("详情应返回已使用次数、上限和用完状态")
        void listCodes_usedCount_shouldReturnUsageDetail() {
            RegistrationInviteBatch batch = batch(1, 2);
            RegistrationInviteCode code = code(10, 1, 2);
            when(registrationInviteBatchMapper.selectById(1)).thenReturn(batch);
            when(registrationInviteCodeMapper.selectList(any(Wrapper.class))).thenReturn(List.of(code));

            List<RegistrationInviteCodeResult> result = registrationInviteService.listCodes(1);

            assertEquals(1, result.size());
            assertEquals(2, result.getFirst().getUsedCount());
            assertEquals(2, result.getFirst().getMaxUses());
            assertTrue(result.getFirst().getExhausted());
        }

    }

    @Nested
    @DisplayName("listUsages")
    class ListUsagesTest {

        @Test
        @DisplayName("应返回使用用户与已删除用户的邮箱快照")
        void listUsages_existingAndDeletedUser_shouldReturnUsageDetail() {
            RegistrationInviteUsage existingUserUsage = usage(1, 10, 7, "current@example.com", 2000L);
            RegistrationInviteUsage deletedUserUsage = usage(2, 10, 8, "deleted@example.com", 1000L);
            User user = new User();
            user.setId(7);
            user.setUsername("zhangsan");
            user.setNickname("张三");
            when(registrationInviteCodeMapper.selectById(10)).thenReturn(code(10, 1, 2));
            when(registrationInviteUsageMapper.selectList(any(Wrapper.class)))
                    .thenReturn(List.of(existingUserUsage, deletedUserUsage));
            when(userMapper.selectBatchIds(List.of(7, 8))).thenReturn(List.of(user));

            List<RegistrationInviteUsageResult> result = registrationInviteService.listUsages(10);

            assertEquals(2, result.size());
            assertEquals("zhangsan", result.getFirst().getUsername());
            assertEquals("张三", result.getFirst().getNickname());
            assertTrue(result.getFirst().getUserExists());
            assertEquals("deleted@example.com", result.get(1).getEmail());
            assertFalse(result.get(1).getUserExists());
        }

    }

    @Nested
    @DisplayName("delete")
    class DeleteTest {

        @Test
        @DisplayName("删除单码时应先删除使用记录")
        void deleteCode_exists_shouldDeleteUsageAndCode() {
            when(registrationInviteCodeMapper.selectById(10)).thenReturn(code(10, 1, 0));

            registrationInviteService.deleteCode(10);

            InOrder inOrder = inOrder(registrationInviteUsageMapper, registrationInviteCodeMapper);
            inOrder.verify(registrationInviteUsageMapper).delete(any(Wrapper.class));
            inOrder.verify(registrationInviteCodeMapper).deleteById(10);
        }

        @Test
        @DisplayName("删除批次时应删除使用记录、邀请码和批次")
        void deleteBatch_exists_shouldCascadeDelete() {
            when(registrationInviteBatchMapper.selectById(1)).thenReturn(batch(1, 2));
            when(registrationInviteCodeMapper.selectList(any(Wrapper.class)))
                    .thenReturn(List.of(code(10, 1, 0), code(11, 1, 1)));

            registrationInviteService.deleteBatch(1);

            verify(registrationInviteUsageMapper).delete(any(Wrapper.class));
            verify(registrationInviteCodeMapper).delete(any(Wrapper.class));
            verify(registrationInviteBatchMapper).deleteById(1);
        }

    }

    @Nested
    @DisplayName("generateBatch 参数与唯一性")
    class GenerateBatchBranchTest {

        @Test
        @DisplayName("生成的邀请码互不相同，只保存哈希和掩码，明文仅随返回值给出")
        void generateBatch_codes_areUniqueHashedAndMasked() {
            when(registrationInviteBatchMapper.insert(any(RegistrationInviteBatch.class))).thenAnswer(invocation -> {
                invocation.<RegistrationInviteBatch>getArgument(0).setId(5);
                return 1;
            });
            GenerateInviteBatchRequest request = new GenerateInviteBatchRequest();
            request.setName("批次");
            request.setCount(20);
            request.setMaxUsesPerCode(3);

            GenerateInviteBatchResult result = registrationInviteService.generateBatch(request, 9);

            ArgumentCaptor<RegistrationInviteBatch> batchCaptor = ArgumentCaptor.forClass(RegistrationInviteBatch.class);
            verify(registrationInviteBatchMapper).insert(batchCaptor.capture());
            assertEquals(5, result.getBatchId());
            assertEquals(9, batchCaptor.getValue().getCreatedBy());
            assertEquals(3, batchCaptor.getValue().getMaxUsesPerCode());
            assertTrue(batchCaptor.getValue().getEnabled());
            assertEquals(20, new HashSet<>(result.getCodes()).size());
            ArgumentCaptor<RegistrationInviteCode> codeCaptor = ArgumentCaptor.forClass(RegistrationInviteCode.class);
            verify(registrationInviteCodeMapper, times(20)).insert(codeCaptor.capture());
            for (int i = 0; i < 20; i++) {
                String plain = result.getCodes().get(i);
                RegistrationInviteCode saved = codeCaptor.getAllValues().get(i);
                assertTrue(plain.matches("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{16}"), plain);
                assertEquals(5, saved.getBatchId());
                assertEquals(SecureUtil.sha256(plain), saved.getCodeHash());
                assertEquals(plain.substring(0, 4) + "********" + plain.substring(12), saved.getMaskedCode());
                assertEquals(0, saved.getUsedCount());
                assertFalse(saved.getRevoked());
            }
        }

        @Test
        @DisplayName("随机码连续十次与已有哈希冲突时放弃生成")
        void generateBatch_persistentCollision_failsWithSystemError() {
            when(registrationInviteCodeMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
            GenerateInviteBatchRequest request = new GenerateInviteBatchRequest();
            request.setCount(1);
            request.setMaxUsesPerCode(1);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationInviteService.generateBatch(request, 1));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            verify(registrationInviteCodeMapper, times(10)).selectCount(any(Wrapper.class));
            verify(registrationInviteCodeMapper, never()).insert(any(RegistrationInviteCode.class));
        }

    }

    @Nested
    @DisplayName("查询与状态更新边界")
    class ManagementBranchTest {

        @Test
        @DisplayName("批次不存在时查询邀请码失败")
        void listCodes_missingBatch_notFound() {
            BizException exception = assertThrows(BizException.class, () -> registrationInviteService.listCodes(1));

            assertEquals(ErrorCode.BIZ_INVITE_BATCH_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("邀请码不存在时查询使用记录失败")
        void listUsages_missingCode_notFound() {
            BizException exception = assertThrows(BizException.class, () -> registrationInviteService.listUsages(10));

            assertEquals(ErrorCode.BIZ_INVITE_CODE_NOT_FOUND.getCode(), exception.getCode());
            verifyNoInteractions(registrationInviteUsageMapper);
        }

        @Test
        @DisplayName("邀请码没有使用记录时返回空列表且不查询用户")
        void listUsages_noUsages_emptyWithoutUserLookup() {
            when(registrationInviteCodeMapper.selectById(10)).thenReturn(code(10, 1, 0));
            when(registrationInviteUsageMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

            assertTrue(registrationInviteService.listUsages(10).isEmpty());
            verifyNoInteractions(userMapper);
        }

        @Test
        @DisplayName("更新批次启用状态并审计变更")
        void updateBatchEnabled_updatesAndAudits() {
            RegistrationInviteBatch batch = batch(1, 2);
            batch.setName("批次");
            batch.setEnabled(true);
            when(registrationInviteBatchMapper.selectById(1)).thenReturn(batch);

            registrationInviteService.updateBatchEnabled(1, false);

            assertFalse(batch.getEnabled());
            assertTrue(batch.getUpdateTime() != null);
            verify(registrationInviteBatchMapper).updateById(batch);
            verify(auditLogService).success(eq(AuditLogActionEnum.INVITE_BATCH_UPDATE), eq("INVITE_BATCH"), eq(1),
                    eq("批次"), eq("更新邀请码批次启用状态"), any());
        }

        @Test
        @DisplayName("批次不存在时不能修改启用状态")
        void updateBatchEnabled_missingBatch_notFound() {
            BizException exception = assertThrows(BizException.class,
                    () -> registrationInviteService.updateBatchEnabled(1, true));

            assertEquals(ErrorCode.BIZ_INVITE_BATCH_NOT_FOUND.getCode(), exception.getCode());
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("撤销邀请码并审计变更")
        void updateCodeRevoked_updatesAndAudits() {
            RegistrationInviteCode code = code(10, 1, 1);
            when(registrationInviteCodeMapper.selectById(10)).thenReturn(code);

            registrationInviteService.updateCodeRevoked(10, true);

            assertTrue(code.getRevoked());
            verify(registrationInviteCodeMapper).updateById(code);
            verify(auditLogService).success(eq(AuditLogActionEnum.INVITE_CODE_UPDATE), eq("INVITE_CODE"), eq(10),
                    eq("ABCD********6789"), eq("更新邀请码撤销状态"), any());
        }

        @Test
        @DisplayName("邀请码不存在时不能修改撤销状态")
        void updateCodeRevoked_missingCode_notFound() {
            BizException exception = assertThrows(BizException.class,
                    () -> registrationInviteService.updateCodeRevoked(10, true));

            assertEquals(ErrorCode.BIZ_INVITE_CODE_NOT_FOUND.getCode(), exception.getCode());
            verify(registrationInviteCodeMapper, never()).updateById(any(RegistrationInviteCode.class));
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("邀请码不存在时删除失败且不删除使用记录")
        void deleteCode_missing_notFoundWithoutDeleting() {
            BizException exception = assertThrows(BizException.class, () -> registrationInviteService.deleteCode(10));

            assertEquals(ErrorCode.BIZ_INVITE_CODE_NOT_FOUND.getCode(), exception.getCode());
            verifyNoInteractions(registrationInviteUsageMapper, auditLogService);
        }

        @Test
        @DisplayName("删除空批次时只删除批次本身")
        void deleteBatch_noCodes_onlyDeletesBatch() {
            RegistrationInviteBatch batch = batch(1, 2);
            batch.setName("空批次");
            when(registrationInviteBatchMapper.selectById(1)).thenReturn(batch);
            when(registrationInviteCodeMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

            registrationInviteService.deleteBatch(1);

            verifyNoInteractions(registrationInviteUsageMapper);
            verify(registrationInviteCodeMapper, never()).delete(any(Wrapper.class));
            verify(registrationInviteBatchMapper).deleteById(1);
            verify(auditLogService).success(eq(AuditLogActionEnum.INVITE_BATCH_DELETE), eq("INVITE_BATCH"), eq(1),
                    eq("空批次"), eq("删除邀请码批次"), any());
        }

        @Test
        @DisplayName("批次不存在时删除失败")
        void deleteBatch_missing_notFound() {
            BizException exception = assertThrows(BizException.class, () -> registrationInviteService.deleteBatch(1));

            assertEquals(ErrorCode.BIZ_INVITE_BATCH_NOT_FOUND.getCode(), exception.getCode());
            verify(registrationInviteBatchMapper, never()).deleteById(1);
        }

    }

    @Nested
    @DisplayName("consume")
    class ConsumeTest {

        @Test
        @DisplayName("邀请码为空时按需要邀请码处理且不查询")
        void consume_nullCode_rejectedWithoutLookup() {
            BizException exception = assertThrows(BizException.class,
                    () -> registrationInviteService.consume(null, 7, "a@example.com", "1.1.1.1"));

            assertEquals(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED.getCode(), exception.getCode());
            verifyNoInteractions(registrationInviteCodeMapper, registrationInviteUsageMapper);
        }

        @Test
        @DisplayName("邀请码不存在时拒绝且不记录使用")
        void consume_unknownCode_rejected() {
            when(registrationInviteCodeMapper.selectOne(any(Wrapper.class))).thenReturn(null);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationInviteService.consume("abcd", 7, "a@example.com", "1.1.1.1"));

            assertEquals(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED.getCode(), exception.getCode());
            verify(registrationInviteCodeMapper, never()).consume(any(), any());
            verifyNoInteractions(registrationInviteUsageMapper);
        }

        @Test
        @DisplayName("原子扣减未命中（已撤销、过期、用尽或批次停用）时拒绝且不记录使用")
        void consume_atomicConsumeRejected_noUsageRecorded() {
            when(registrationInviteCodeMapper.selectOne(any(Wrapper.class))).thenReturn(code(10, 1, 0));
            when(registrationInviteCodeMapper.consume(eq(10), any(Date.class))).thenReturn(0);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationInviteService.consume("ABCDEFGH23456789", 7, "a@example.com", "1.1.1.1"));

            assertEquals(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED.getCode(), exception.getCode());
            verifyNoInteractions(registrationInviteUsageMapper);
        }

        @Test
        @DisplayName("扣减成功后记录使用人、邮箱、IP 和与扣减一致的时间")
        void consume_success_recordsUsage() {
            when(registrationInviteCodeMapper.selectOne(any(Wrapper.class))).thenReturn(code(10, 1, 0));
            when(registrationInviteCodeMapper.consume(eq(10), any(Date.class))).thenReturn(1);

            registrationInviteService.consume(" abcdefgh23456789 ", 7, "a@example.com", "1.1.1.1");

            ArgumentCaptor<Date> consumedAt = ArgumentCaptor.forClass(Date.class);
            verify(registrationInviteCodeMapper).consume(eq(10), consumedAt.capture());
            ArgumentCaptor<RegistrationInviteUsage> usage = ArgumentCaptor.forClass(RegistrationInviteUsage.class);
            verify(registrationInviteUsageMapper).insert(usage.capture());
            assertEquals(10, usage.getValue().getInviteCodeId());
            assertEquals(7, usage.getValue().getUserId());
            assertEquals("a@example.com", usage.getValue().getEmail());
            assertEquals("1.1.1.1", usage.getValue().getRequestIp());
            assertEquals(consumedAt.getValue(), usage.getValue().getUsedAt());
        }

    }

    private RegistrationInviteBatch batch(Integer id, Integer maxUsesPerCode) {
        RegistrationInviteBatch batch = new RegistrationInviteBatch();
        batch.setId(id);
        batch.setMaxUsesPerCode(maxUsesPerCode);
        return batch;
    }

    private RegistrationInviteCode code(Integer id, Integer batchId, Integer usedCount) {
        RegistrationInviteCode code = new RegistrationInviteCode();
        code.setId(id);
        code.setBatchId(batchId);
        code.setCode("ABCDEFGH23456789");
        code.setMaskedCode("ABCD********6789");
        code.setUsedCount(usedCount);
        code.setRevoked(false);
        return code;
    }

    private RegistrationInviteUsage usage(Integer id, Integer codeId, Integer userId, String email, long usedAt) {
        RegistrationInviteUsage usage = new RegistrationInviteUsage();
        usage.setId(id);
        usage.setInviteCodeId(codeId);
        usage.setUserId(userId);
        usage.setEmail(email);
        usage.setUsedAt(new Date(usedAt));
        return usage;
    }

}