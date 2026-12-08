package im.zhaojun.zfile.module.share.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;
import java.util.HashSet;

@Service
@RequiredArgsConstructor
public class DemoShareService {

    private static final int MAX_ACTIVE_SHARES = 10;

    private final ShareLinkMapper mapper;

    private final ShareLinkCommandService shareLinkCommandService;

    public void validate(CreateShareLinkRequest request) {
        long deadline = System.currentTimeMillis() + Duration.ofHours(1).toMillis();
        if (request.getExpireDate() == null) {
            request.setExpireDate(new Date(deadline));
        } else if (request.getExpireDate().getTime() > deadline) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "演示分享的有效期最长为一小时");
        }
        if (Boolean.TRUE.equals(request.getIgnoreFolderPassword())) {
            throw new BizException(ErrorCode.DEMO_SITE_DISABLE_OPERATOR, "演示分享须保留文件夹密码");
        }
        FileUtils.checkPathSecurity(request.getSharePath());
        request.getShareEntries().forEach(entry -> FileUtils.checkNameSecurity(entry.getName().trim()));
    }

    public void insert(ShareLink shareLink, String clientIp) {
        String prefix = DigestUtil.sha256Hex(clientIp) + "-";
        shareLinkCommandService.deleteExpiredDemoLinks();
        var occupied = new HashSet<>(mapper.selectObjs(Wrappers.<ShareLink>lambdaQuery()
                .select(ShareLink::getDemoSlot).likeRight(ShareLink::getDemoSlot, prefix)));
        for (int index = 0; index < MAX_ACTIVE_SHARES; index++) {
            String slot = prefix + index;
            if (occupied.contains(slot)) {
                continue;
            }
            shareLink.setDemoSlot(slot);
            try {
                mapper.insert(shareLink);
                return;
            } catch (DuplicateKeyException e) {
                if (!mapper.exists(Wrappers.<ShareLink>lambdaQuery().eq(ShareLink::getDemoSlot, slot))) {
                    throw e;
                }
            }
        }
        throw new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT, "当前 IP 已有 10 个有效的演示分享，请在分享过期后重试");
    }

}