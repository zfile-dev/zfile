package im.zhaojun.zfile.module.registration.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.crypto.SecureUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteBatchMapper;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteCodeMapper;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteUsageMapper;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteBatch;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteCode;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteUsage;
import im.zhaojun.zfile.module.registration.model.request.GenerateInviteBatchRequest;
import im.zhaojun.zfile.module.registration.model.result.GenerateInviteBatchResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteBatchResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteCodeResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteUsageResult;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 注册邀请码管理与消费服务。
 */
@Service
public class RegistrationInviteService {

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    @Resource
    private RegistrationInviteBatchMapper registrationInviteBatchMapper;

    @Resource
    private RegistrationInviteCodeMapper registrationInviteCodeMapper;

    @Resource
    private RegistrationInviteUsageMapper registrationInviteUsageMapper;

    @Resource
    private UserMapper userMapper;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 批量生成邀请码。
     *
     * @param   request
     *          生成参数
     * @param   operatorId
     *          管理员 ID
     * @return  批次 ID 与本批邀请码明文；明文同时入库，之后可通过 {@link #listCodes} 再次查看，供管理端复制和导出
     */
    @Transactional(rollbackFor = Exception.class)
    public GenerateInviteBatchResult generateBatch(GenerateInviteBatchRequest request, Integer operatorId) {
        Date now = new Date();
        RegistrationInviteBatch batch = new RegistrationInviteBatch();
        batch.setName(request.getName());
        batch.setRemark(request.getRemark());
        batch.setMaxUsesPerCode(request.getMaxUsesPerCode());
        batch.setExpiresAt(request.getExpiresAt());
        batch.setEnabled(true);
        batch.setCreatedBy(operatorId);
        batch.setCreateTime(now);
        batch.setUpdateTime(now);
        registrationInviteBatchMapper.insert(batch);

        List<String> plainCodes = new ArrayList<>(request.getCount());
        for (int i = 0; i < request.getCount(); i++) {
            String plainCode = generateUniqueCode();
            RegistrationInviteCode code = new RegistrationInviteCode();
            code.setBatchId(batch.getId());
            code.setCode(plainCode);
            code.setCodeHash(hash(plainCode));
            code.setMaskedCode(mask(plainCode));
            code.setUsedCount(0);
            code.setRevoked(false);
            registrationInviteCodeMapper.insert(code);
            plainCodes.add(plainCode);
        }
        Map<String, Object> detail = buildBatchAuditDetail(null, batch);
        detail.put("codeCount", request.getCount());
        auditLogService.success(AuditLogActionEnum.INVITE_BATCH_CREATE, "INVITE_BATCH", batch.getId(),
                batch.getName(), "生成邀请码批次", detail);
        return new GenerateInviteBatchResult(batch.getId(), plainCodes);
    }

    public List<RegistrationInviteBatchResult> listBatches() {
        return registrationInviteBatchMapper.selectManagementList();
    }

    public List<RegistrationInviteCodeResult> listCodes(Integer batchId) {
        RegistrationInviteBatch batch = getBatch(batchId);
        return registrationInviteCodeMapper.selectList(Wrappers.<RegistrationInviteCode>lambdaQuery()
                .eq(RegistrationInviteCode::getBatchId, batchId)
                .orderByAsc(RegistrationInviteCode::getId))
                .stream()
                .map(code -> toResult(code, batch.getMaxUsesPerCode()))
                .toList();
    }

    public List<RegistrationInviteUsageResult> listUsages(Integer codeId) {
        if (registrationInviteCodeMapper.selectById(codeId) == null) {
            throw new BizException(ErrorCode.BIZ_INVITE_CODE_NOT_FOUND);
        }
        List<RegistrationInviteUsage> usages = registrationInviteUsageMapper.selectList(
                Wrappers.<RegistrationInviteUsage>lambdaQuery()
                        .eq(RegistrationInviteUsage::getInviteCodeId, codeId)
                        .orderByDesc(RegistrationInviteUsage::getUsedAt, RegistrationInviteUsage::getId));
        if (usages.isEmpty()) {
            return List.of();
        }
        List<Integer> userIds = usages.stream()
                .map(RegistrationInviteUsage::getUserId)
                .distinct()
                .toList();
        Map<Integer, User> userMap = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return usages.stream()
                .map(usage -> toUsageResult(usage, userMap.get(usage.getUserId())))
                .toList();
    }

    /**
     * 修改邀请码批次启用状态。
     *
     * @param   batchId
     *          批次 ID
     * @param   enabled
     *          是否启用
     */
    public void updateBatchEnabled(Integer batchId, boolean enabled) {
        RegistrationInviteBatch batch = getBatch(batchId);
        Boolean oldEnabled = batch.getEnabled();
        batch.setEnabled(enabled);
        batch.setUpdateTime(new Date());
        registrationInviteBatchMapper.updateById(batch);
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "enabled", oldEnabled, enabled);
        auditLogService.success(AuditLogActionEnum.INVITE_BATCH_UPDATE, "INVITE_BATCH", batchId,
                batch.getName(), "更新邀请码批次启用状态", AuditValueFormatter.buildChangeDetail(changes));
    }

    /**
     * 修改单个邀请码撤销状态。
     *
     * @param   codeId
     *          邀请码 ID
     * @param   revoked
     *          是否撤销
     */
    public void updateCodeRevoked(Integer codeId, boolean revoked) {
        RegistrationInviteCode code = registrationInviteCodeMapper.selectById(codeId);
        if (code == null) {
            throw new BizException(ErrorCode.BIZ_INVITE_CODE_NOT_FOUND);
        }
        Boolean oldRevoked = code.getRevoked();
        code.setRevoked(revoked);
        registrationInviteCodeMapper.updateById(code);
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "revoked", oldRevoked, revoked);
        auditLogService.success(AuditLogActionEnum.INVITE_CODE_UPDATE, "INVITE_CODE", codeId,
                code.getMaskedCode(), "更新邀请码撤销状态", AuditValueFormatter.buildChangeDetail(changes));
    }

    /**
     * 删除单个邀请码及其使用记录。
     *
     * @param   codeId
     *          邀请码 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteCode(Integer codeId) {
        RegistrationInviteCode code = registrationInviteCodeMapper.selectById(codeId);
        if (code == null) {
            throw new BizException(ErrorCode.BIZ_INVITE_CODE_NOT_FOUND);
        }
        registrationInviteUsageMapper.delete(Wrappers.<RegistrationInviteUsage>lambdaQuery()
                .eq(RegistrationInviteUsage::getInviteCodeId, codeId));
        registrationInviteCodeMapper.deleteById(codeId);
        auditLogService.success(AuditLogActionEnum.INVITE_CODE_DELETE, "INVITE_CODE", codeId,
                code.getMaskedCode(), "删除邀请码");
    }

    /**
     * 删除邀请码批次、批次内所有邀请码及使用记录。
     *
     * @param   batchId
     *          批次 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteBatch(Integer batchId) {
        RegistrationInviteBatch batch = getBatch(batchId);
        List<Integer> codeIds = registrationInviteCodeMapper.selectList(
                        Wrappers.<RegistrationInviteCode>lambdaQuery()
                                .eq(RegistrationInviteCode::getBatchId, batchId))
                .stream()
                .map(RegistrationInviteCode::getId)
                .toList();
        if (!codeIds.isEmpty()) {
            registrationInviteUsageMapper.delete(Wrappers.<RegistrationInviteUsage>lambdaQuery()
                    .in(RegistrationInviteUsage::getInviteCodeId, codeIds));
            registrationInviteCodeMapper.delete(Wrappers.<RegistrationInviteCode>lambdaQuery()
                    .eq(RegistrationInviteCode::getBatchId, batchId));
        }
        registrationInviteBatchMapper.deleteById(batchId);
        Map<String, Object> detail = buildBatchAuditDetail(batch, null);
        detail.put("codeCount", codeIds.size());
        auditLogService.success(AuditLogActionEnum.INVITE_BATCH_DELETE, "INVITE_BATCH", batchId,
                batch.getName(), "删除邀请码批次", detail);
    }

    /**
     * 在当前注册事务中消费邀请码并记录使用人。
     *
     * @param   rawCode
     *          邀请码明文
     * @param   userId
     *          注册用户 ID
     * @param   email
     *          注册邮箱
     * @param   requestIp
     *          请求 IP
     */
    public void consume(String rawCode, Integer userId, String email, String requestIp) {
        if (rawCode == null) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED);
        }
        RegistrationInviteCode code = registrationInviteCodeMapper.selectOne(Wrappers.<RegistrationInviteCode>lambdaQuery()
                .eq(RegistrationInviteCode::getCodeHash, hash(rawCode.trim().toUpperCase(Locale.ROOT))));
        Date now = new Date();
        if (code == null || registrationInviteCodeMapper.consume(code.getId(), now) != 1) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED);
        }
        RegistrationInviteUsage usage = new RegistrationInviteUsage();
        usage.setInviteCodeId(code.getId());
        usage.setUserId(userId);
        usage.setEmail(email);
        usage.setRequestIp(requestIp);
        usage.setUsedAt(now);
        registrationInviteUsageMapper.insert(usage);
    }

    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = RandomUtil.randomString(CODE_ALPHABET, 16);
            if (registrationInviteCodeMapper.selectCount(Wrappers.<RegistrationInviteCode>lambdaQuery()
                    .eq(RegistrationInviteCode::getCodeHash, hash(code))) == 0) {
                return code;
            }
        }
        throw new BizException(ErrorCode.SYSTEM_ERROR);
    }

    private String hash(String code) {
        return SecureUtil.sha256(code);
    }

    private String mask(String code) {
        return code.substring(0, 4) + "********" + code.substring(code.length() - 4);
    }

    private RegistrationInviteBatch getBatch(Integer batchId) {
        RegistrationInviteBatch batch = registrationInviteBatchMapper.selectById(batchId);
        if (batch == null) {
            throw new BizException(ErrorCode.BIZ_INVITE_BATCH_NOT_FOUND);
        }
        return batch;
    }

    private Map<String, Object> buildBatchAuditDetail(RegistrationInviteBatch oldBatch,
                                                      RegistrationInviteBatch newBatch) {
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "name", value(oldBatch, RegistrationInviteBatch::getName),
                value(newBatch, RegistrationInviteBatch::getName));
        AuditValueFormatter.addChange(changes, "remark", value(oldBatch, RegistrationInviteBatch::getRemark),
                value(newBatch, RegistrationInviteBatch::getRemark));
        AuditValueFormatter.addChange(changes, "maxUsesPerCode",
                value(oldBatch, RegistrationInviteBatch::getMaxUsesPerCode),
                value(newBatch, RegistrationInviteBatch::getMaxUsesPerCode));
        AuditValueFormatter.addChange(changes, "expiresAt",
                value(oldBatch, RegistrationInviteBatch::getExpiresAt),
                value(newBatch, RegistrationInviteBatch::getExpiresAt));
        AuditValueFormatter.addChange(changes, "enabled", value(oldBatch, RegistrationInviteBatch::getEnabled),
                value(newBatch, RegistrationInviteBatch::getEnabled));
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    private <T> T value(RegistrationInviteBatch batch,
                        java.util.function.Function<RegistrationInviteBatch, T> getter) {
        return batch == null ? null : getter.apply(batch);
    }

    private RegistrationInviteCodeResult toResult(RegistrationInviteCode code, Integer maxUses) {
        RegistrationInviteCodeResult result = new RegistrationInviteCodeResult();
        result.setId(code.getId());
        result.setBatchId(code.getBatchId());
        result.setCode(code.getCode());
        result.setMaskedCode(code.getMaskedCode());
        result.setUsedCount(code.getUsedCount());
        result.setMaxUses(maxUses);
        result.setRevoked(code.getRevoked());
        result.setExhausted(code.getUsedCount() >= maxUses);
        result.setLastUsedAt(code.getLastUsedAt());
        return result;
    }

    private RegistrationInviteUsageResult toUsageResult(RegistrationInviteUsage usage, User user) {
        RegistrationInviteUsageResult result = new RegistrationInviteUsageResult();
        result.setUserId(usage.getUserId());
        result.setEmail(usage.getEmail());
        result.setUsedAt(usage.getUsedAt());
        result.setUserExists(user != null);
        if (user != null) {
            result.setUsername(user.getUsername());
            result.setNickname(user.getNickname());
        }
        return result;
    }

}