package im.zhaojun.zfile.module.sso.service;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import org.springframework.stereotype.Component;

/**
 * 外部身份字段提取与长度约束组件。
 */
@Component
public class ExternalIdentityFieldExtractor {

    private static final int SUBJECT_MAX_LENGTH = 512;

    private static final int DISPLAY_FIELD_MAX_LENGTH = 255;

    private static final int AVATAR_MAX_LENGTH = 2048;

    /**
     * 提取必填 subject，仅接受 JSON 标量。
     *
     * @param   node
     *          外部响应 JSON
     * @param   path
     *          字段路径
     * @return  subject
     */
    public String subject(JsonNode node, String path) {
        Object value = JsonUtil.getByPath(node, path);
        if (value == null || value instanceof JsonNode) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        String subject = String.valueOf(value);
        if (StringUtils.isBlank(subject) || subject.length() > SUBJECT_MAX_LENGTH) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        return subject;
    }

    /**
     * 提取可选展示字段。
     *
     * @param   node
     *          外部响应 JSON
     * @param   path
     *          字段路径
     * @return  截断后的展示值
     */
    public String display(JsonNode node, String path) {
        return scalar(node, path, DISPLAY_FIELD_MAX_LENGTH);
    }

    /**
     * 提取可选头像字段。
     *
     * @param   node
     *          外部响应 JSON
     * @param   path
     *          字段路径
     * @return  截断后的头像值
     */
    public String avatar(JsonNode node, String path) {
        return scalar(node, path, AVATAR_MAX_LENGTH);
    }

    private String scalar(JsonNode node, String path, int maxLength) {
        if (node == null || StringUtils.isBlank(path)) {
            return null;
        }
        Object value = JsonUtil.getByPath(node, path);
        if (value == null || value instanceof JsonNode) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

}