package im.zhaojun.zfile.module.user.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * 密码策略服务：负责密码最低强度校验、历史不可重复校验、过期判断.
 *
 * <p>强度算法与前端 {@code PasswordStrengthIndicator} 保持一致，确保前后端判定结果相同。
 *
 * @author zhaojun
 */
@Service
public class PasswordPolicyService {

    /**
     * 历史密码最多保留条数，同时是「禁止重复使用最近密码次数」配置的上限，防止 password_history 字段无限增长。
     */
    private static final int MAX_HISTORY_SIZE = 24;

    /** 计算密码强度时未传入有效阈值所用的位数。 */
    private static final int DEFAULT_MIN_LENGTH = 8;

    /**
     * 一天的毫秒数，用于密码过期计算。
     */
    private static final long MILLIS_PER_DAY = 86_400_000L;

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 计算密码强度档位，与前端 PasswordStrengthIndicator 算法保持一致：
     * 长度 ≥ minLength 记 1 分，同时含字母与数字记 1 分，含非字母数字符号记 1 分；
     * 总分 ≤ 1 归为较弱。
     *
     * @param   rawPassword
     *          明文密码
     * @param   minLength
     *          长度项的达标阈值，≤0 时使用默认值 8
     * @return  强度档位：0 未设置，1 较弱，2 中等，3 较强
     */
    public int calcStrength(String rawPassword, int minLength) {
        if (StrUtil.isEmpty(rawPassword)) {
            return 0;
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        boolean hasSymbol = false;
        for (int i = 0; i < rawPassword.length(); i++) {
            char c = rawPassword.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                hasLetter = true;
            } else if (c >= '0' && c <= '9') {
                hasDigit = true;
            } else {
                hasSymbol = true;
            }
        }
        int score = 0;
        if (rawPassword.length() >= (minLength > 0 ? minLength : DEFAULT_MIN_LENGTH)) {
            score++;
        }
        if (hasLetter && hasDigit) {
            score++;
        }
        if (hasSymbol) {
            score++;
        }
        return score <= 1 ? 1 : score;
    }

    /**
     * 校验明文密码是否达到配置的最低强度，不达标抛出异常。
     *
     * @param   rawPassword
     *          明文密码
     */
    public void validateStrength(String rawPassword) {
        SystemConfigDTO config = getConfig();
        Integer min = config.getPasswordMinStrength();
        if (min == null || min < 1 || min > 3) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "密码最低强度配置无效: " + min);
        }
        if (calcStrength(rawPassword, resolveMinLength(config)) < min) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_TOO_WEAK);
        }
    }

    /**
     * 校验明文密码是否达到配置的最少长度，不足抛出异常。
     *
     * @param   rawPassword
     *          明文密码
     */
    public void validateLength(String rawPassword) {
        int minLength = resolveMinLength(getConfig());
        if (StrUtil.length(rawPassword) < minLength) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_TOO_WEAK, "密码长度至少 " + minLength + " 位");
        }
    }

    /**
     * 解析配置的密码最少位数；配置缺失或非法时终止校验。
     *
     * @param   config
     *          系统配置
     * @return  密码最少位数
     */
    private int resolveMinLength(SystemConfigDTO config) {
        Integer minLength = config.getPasswordMinLength();
        if (minLength == null || minLength < 4 || minLength > 128) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "密码最少位数配置无效: " + minLength);
        }
        return minLength;
    }

    /**
     * 判断用户密码是否已过期（自上次修改超过配置的过期天数）。
     *
     * @param   user
     *          用户实体
     * @return  是否已过期；未配置过期、无密码或无修改时间均视为未过期
     */
    public boolean isPasswordExpired(User user) {
        if (user == null || StrUtil.isBlank(user.getPassword())) {
            return false;
        }
        SystemConfigDTO config = getConfig();
        if (Boolean.FALSE.equals(config.getPasswordLoginEnable())
                || !LoginPolicy.allows(user.getLoginPolicy(), LoginType.PASSWORD)) {
            return false;
        }
        Integer days = config.getPasswordExpireDays();
        if (days == null || days < 0 || days > 3650) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "密码过期天数配置无效: " + days);
        }
        if (days == 0) {
            return false;
        }
        Date updateTime = user.getPasswordUpdateTime();
        if (updateTime == null) {
            return false;
        }
        long ageMillis = System.currentTimeMillis() - updateTime.getTime();
        return ageMillis > days * MILLIS_PER_DAY;
    }

    /**
     * 依次校验密码强度、历史不可重复校验，并计算新密码哈希与历史密码。历史校验与哈希计算较慢，在事务外调用，
     * 结果由写入用户的事务以 {@link #apply} 设置，避免事务长时间占用数据库写锁。
     *
     * @param   user
     *          目标用户的当前状态，新用户没有密码与历史
     * @param   rawPassword
     *          明文新密码
     * @return  准备写入的密码
     */
    public PreparedPassword prepare(User user, String rawPassword) {
        String oldHash = user.getPassword();
        String oldSalt = user.getSalt();
        String oldHistoryJson = user.getPasswordHistory();

        validateLength(rawPassword);
        validateStrength(rawPassword);
        validateHistory(oldHash, oldSalt, oldHistoryJson, rawPassword);

        return new PreparedPassword(oldHash, PasswordVerifyUtils.hash(rawPassword), new Date(),
                buildNewHistory(oldHash, oldSalt, oldHistoryJson));
    }

    /**
     * 把 {@link #prepare} 计算的密码设置到用户上。用户当前密码须与准备时相同，否则期间密码已被修改，
     * 按当时历史做的不可重复校验不再有效。
     *
     * @param   user
     *          目标用户，在写入事务中读取
     * @param   prepared
     *          准备写入的密码
     */
    public void apply(User user, PreparedPassword prepared) {
        if (!Objects.equals(user.getPassword(), prepared.previousHash())) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_CHANGED_CONCURRENTLY);
        }
        user.setPassword(prepared.hash());
        user.setSalt(PasswordVerifyUtils.NO_SALT);
        user.setPasswordUpdateTime(prepared.updateTime());
        user.setPasswordHistory(prepared.historyJson());
    }

    /**
     * 校验新密码是否命中最近 N 次（含当前）历史密码。
     *
     * @param   oldHash
     *          当前密码哈希
     * @param   oldSalt
     *          当前密码盐值
     * @param   oldHistoryJson
     *          历史密码 JSON
     * @param   rawPassword
     *          明文新密码
     */
    private void validateHistory(String oldHash, String oldSalt, String oldHistoryJson, String rawPassword) {
        Integer count = getConfig().getPasswordHistoryCount();
        if (count == null || count < 0 || count > MAX_HISTORY_SIZE) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "密码历史次数配置无效: " + count);
        }
        if (count == 0) {
            return;
        }
        List<PasswordHistoryItem> recent = buildRecentList(oldHash, oldSalt, oldHistoryJson);
        int limit = Math.min(count, recent.size());
        for (int i = 0; i < limit; i++) {
            PasswordHistoryItem item = recent.get(i);
            if (PasswordVerifyUtils.verify(item.hash(), item.salt(), rawPassword)) {
                throw new BizException(ErrorCode.BIZ_PASSWORD_RECENTLY_USED);
            }
        }
    }

    /**
     * 构建改密后的历史密码 JSON：将旧密码并入历史最前，并截断到上限。
     *
     * @param   oldHash
     *          旧密码哈希
     * @param   oldSalt
     *          旧密码盐值
     * @param   oldHistoryJson
     *          旧历史密码 JSON
     * @return  新历史密码 JSON
     */
    private String buildNewHistory(String oldHash, String oldSalt, String oldHistoryJson) {
        List<PasswordHistoryItem> list = buildRecentList(oldHash, oldSalt, oldHistoryJson);
        if (list.size() > MAX_HISTORY_SIZE) {
            list = new ArrayList<>(list.subList(0, MAX_HISTORY_SIZE));
        }
        return toHistoryJson(list);
    }

    /**
     * 组装"最近使用过的密码"列表：当前密码在最前，其后接历史密码。
     *
     * @param   oldHash
     *          当前密码哈希
     * @param   oldSalt
     *          当前密码盐值
     * @param   oldHistoryJson
     *          历史密码 JSON
     * @return  最近使用过的密码列表（最近在前）
     */
    private List<PasswordHistoryItem> buildRecentList(String oldHash, String oldSalt, String oldHistoryJson) {
        List<PasswordHistoryItem> list = new ArrayList<>();
        if (StrUtil.isNotBlank(oldHash)) {
            list.add(new PasswordHistoryItem(oldHash, oldSalt));
        }
        list.addAll(parseHistory(oldHistoryJson));
        return list;
    }

    /**
     * 解析历史密码 JSON，损坏时按空历史处理，避免阻断改密。
     *
     * @param   historyJson
     *          历史密码 JSON
     * @return  历史密码列表
     */
    private List<PasswordHistoryItem> parseHistory(String historyJson) {
        if (StrUtil.isBlank(historyJson)) {
            return new ArrayList<>();
        }
        try {
            ArrayNode historyArray = JsonUtil.parseArrayNode(historyJson);
            List<PasswordHistoryItem> result = new ArrayList<>();
            if (historyArray == null) {
                return result;
            }
            for (JsonNode node : historyArray) {
                if (!node.isObject()) {
                    continue;
                }
                String hash = textOrNull(node.get("hash"));
                if (StrUtil.isBlank(hash)) {
                    continue;
                }
                result.add(new PasswordHistoryItem(hash, textOrNull(node.get("salt"))));
            }
            return result;
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    /**
     * 序列化历史密码列表。历史密码仅含 hash/salt 两个字段，手工读写 JSON 节点，
     * 避免依赖 PasswordHistoryItem 的反射配置。
     *
     * @param   list
     *          历史密码列表
     * @return  历史密码 JSON
     */
    private String toHistoryJson(List<PasswordHistoryItem> list) {
        ArrayNode historyArray = JsonUtil.createArray();
        for (PasswordHistoryItem item : list) {
            ObjectNode node = JsonUtil.createObject();
            node.put("hash", item.hash());
            node.put("salt", item.salt());
            historyArray.add(node);
        }
        return JsonUtil.toJson(historyArray);
    }

    private String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.asText();
    }

    private SystemConfigDTO getConfig() {
        return systemConfigService.getSystemConfig();
    }

    /**
     * 历史密码条目：保存哈希与盐值，用于后续与候选明文逐条比对。
     */
    public record PasswordHistoryItem(String hash, String salt) {

    }

    /**
     * 事务外准备好的新密码。
     *
     * @param   previousHash
     *          准备时用户的当前密码哈希，新用户为 null
     * @param   hash
     *          新密码哈希
     * @param   updateTime
     *          密码修改时间
     * @param   historyJson
     *          写入的历史密码
     */
    public record PreparedPassword(String previousHash, String hash, Date updateTime, String historyJson) {
    }

}