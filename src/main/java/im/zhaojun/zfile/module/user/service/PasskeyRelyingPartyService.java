package im.zhaojun.zfile.module.user.service;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.TimedCache;
import com.yubico.webauthn.AssertionRequest;
import com.yubico.webauthn.CredentialRepository;
import com.yubico.webauthn.RegisteredCredential;
import com.yubico.webauthn.RelyingParty;
import com.yubico.webauthn.data.*;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Passkey Relying Party 服务
 * 封装 Yubico java-webauthn-server 的 RelyingParty 初始化和 Challenge 缓存逻辑
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasskeyRelyingPartyService {

    /**
     * Challenge 缓存过期时间（5 分钟）
     */
    private static final long CHALLENGE_TIMEOUT_MS = 5 * 60 * 1000L;

    private final SystemConfigService systemConfigService;

    private final UserPasskeyMapper userPasskeyMapper;

    private final UserQueryService userQueryService;

    /**
     * 注册 Challenge 缓存：key = challenge (Base64URL), value = PublicKeyCredentialCreationOptions
     */
    private final TimedCache<String, PublicKeyCredentialCreationOptions> registrationChallengeCache =
            CacheUtil.newTimedCache(CHALLENGE_TIMEOUT_MS);

    /**
     * 认证 Challenge 缓存：key = challenge (Base64URL), value = AssertionRequest
     */
    private final TimedCache<String, AssertionRequest> assertionChallengeCache =
            CacheUtil.newTimedCache(CHALLENGE_TIMEOUT_MS);

    @PostConstruct
    public void init() {
        registrationChallengeCache.schedulePrune(60 * 1000L);
        assertionChallengeCache.schedulePrune(60 * 1000L);
    }

    /**
     * 构建 RelyingParty；域名配置可在运行期修改，因此每次调用重新构建。
     */
    public RelyingParty buildRelyingParty() {
        String rpId = resolveRpId();
        String rpName = resolveRpName();

        RelyingPartyIdentity rpIdentity = RelyingPartyIdentity.builder()
                .id(rpId)
                .name(rpName)
                .build();

        return RelyingParty.builder()
                .identity(rpIdentity)
                .credentialRepository(buildCredentialRepository())
                .origins(resolveAllowedOrigins())
                .build();
    }

    /**
     * 解析 RP ID（域名部分，不含协议和端口）
     */
    private String resolveRpId() {
        String frontOrigin = resolveFrontOriginForPasskey();
        if (StringUtils.isNotBlank(frontOrigin)) {
            String host = UrlUtils.getDomain(frontOrigin);
            if (StringUtils.isNotBlank(host)) {
                return host;
            }
        }

        return "localhost";
    }

    /**
     * 解析 RP 名称
     */
    private String resolveRpName() {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        String siteName = config.getSiteName();
        return siteName != null && !siteName.isEmpty() ? siteName : "ZFile";
    }

    /**
     * 解析允许的 Origins
     */
    private Set<String> resolveAllowedOrigins() {
        String frontOrigin = resolveFrontOriginForPasskey();
        if (StringUtils.isNotBlank(frontOrigin)) {
            return Set.of(frontOrigin);
        }

        // 没有请求上下文时使用 localhost，以便构建 RelyingParty。
        return Set.of("http://localhost:8080", "https://localhost:8080");
    }

    /**
     * 按 frontDomain、请求 Origin、getRealFrontDomain() 顺序解析前端 Origin，格式为 scheme://host[:port]。
     */
    private String resolveFrontOriginForPasskey() {
        SystemConfigDTO config = systemConfigService.getSystemConfig();

        String configFrontDomain = config.getFrontDomain();
        if (StringUtils.isNotBlank(configFrontDomain)) {
            return normalizeOrigin(configFrontDomain, "frontDomain");
        }

        String requestOrigin = RequestHolder.getOriginAddress();
        if (StringUtils.isNotBlank(requestOrigin)) {
            String normalizedOrigin = normalizeOrigin(requestOrigin, "Origin");

            // 仅提示：检测到前后端分离但未配置 frontDomain，建议配置以避免域名变化导致 Passkey 失效。
            String serverAddress = RequestHolder.getRequestServerAddress();
            if (StringUtils.isNotBlank(serverAddress)) {
                String originHost = UrlUtils.getDomain(normalizedOrigin);
                String serverHost = UrlUtils.getDomain(serverAddress);
                if (StringUtils.isNotBlank(originHost) && StringUtils.isNotBlank(serverHost)
                        && !StringUtils.equalsIgnoreCase(originHost, serverHost)) {
                    log.warn("检测到前后端分离但未配置 frontDomain，Passkey 将使用请求 Origin 作为前端地址，建议在后台配置 frontDomain。origin={}, serverAddress={}",
                            normalizedOrigin, serverAddress);
                }
            }

            return normalizedOrigin;
        }

        String realFrontDomain = systemConfigService.getRealFrontDomain();
        if (StringUtils.isNotBlank(realFrontDomain)) {
            return normalizeOrigin(realFrontDomain, "realFrontDomain");
        }

        return null;
    }

    private String normalizeOrigin(String url, String sourceName) {
        String trimmedUrl = StringUtils.trim(url);
        if (!UrlUtils.hasScheme(trimmedUrl)) {
            log.warn("Passkey {} 未包含协议（http/https），将导致 WebAuthn Origin 校验失败: {}", sourceName, trimmedUrl);
            throw new BizException(ErrorCode.BIZ_PASSKEY_CONFIG_INVALID,
                    "Passkey 前端域名格式错误，请填写包含协议的完整地址（如 https://example.com）");
        }

        try {
            URL parsed = new URL(trimmedUrl);
            String protocol = parsed.getProtocol();
            String host = parsed.getHost();
            int port = parsed.getPort();

            if (StringUtils.isBlank(protocol) || StringUtils.isBlank(host)) {
                log.warn("Passkey {} 解析 Origin 失败，url: {}", sourceName, trimmedUrl);
                throw new BizException(ErrorCode.BIZ_PASSKEY_CONFIG_INVALID,
                        "Passkey 前端域名格式错误，请检查 frontDomain/当前访问域名");
            }

            // 默认端口不写出，避免与浏览器 Origin 不一致
            if (port == -1 || ("https".equalsIgnoreCase(protocol) && port == 443) || ("http".equalsIgnoreCase(protocol) && port == 80)) {
                return protocol + "://" + host;
            }

            return protocol + "://" + host + ":" + port;
        } catch (MalformedURLException e) {
            log.warn("Passkey {} 格式不正确，url: {}", sourceName, trimmedUrl);
            throw new BizException(ErrorCode.BIZ_PASSKEY_CONFIG_INVALID,
                    "Passkey 前端域名格式错误，请检查 frontDomain/当前访问域名");
        }
    }

    /**
     * 构建 CredentialRepository
     */
    private CredentialRepository buildCredentialRepository() {
        return new CredentialRepository() {
            @Override
            public Set<PublicKeyCredentialDescriptor> getCredentialIdsForUsername(String username) {
                Integer userId = userQueryService.getIdByUsername(username);
                if (userId == null) {
                    return Collections.emptySet();
                }
                List<UserPasskey> passkeys = userPasskeyMapper.listByUserId(userId);
                return passkeys.stream()
                        .map(pk -> {
                            try {
                                return PublicKeyCredentialDescriptor.builder()
                                        .id(ByteArray.fromBase64Url(pk.getCredentialId()))
                                        .type(PublicKeyCredentialType.PUBLIC_KEY)
                                        .transports(parseTransports(pk.getTransports()))
                                        .build();
                            } catch (Exception e) {
                                log.warn("解析凭证 ID 失败: {}", pk.getCredentialId(), e);
                                return null;
                            }
                        })
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
            }

            @Override
            public Optional<ByteArray> getUserHandleForUsername(String username) {
                Integer userId = userQueryService.getIdByUsername(username);
                if (userId == null) {
                    return Optional.empty();
                }
                return Optional.of(new ByteArray(userId.toString().getBytes()));
            }

            @Override
            public Optional<String> getUsernameForUserHandle(ByteArray userHandle) {
                try {
                    int userId = Integer.parseInt(new String(userHandle.getBytes()));
                    User user = userQueryService.getById(userId);
                    return user != null ? Optional.of(user.getUsername()) : Optional.empty();
                } catch (NumberFormatException e) {
                    return Optional.empty();
                }
            }

            @Override
            public Optional<RegisteredCredential> lookup(ByteArray credentialId, ByteArray userHandle) {
                String credentialIdBase64 = credentialId.getBase64Url();
                UserPasskey passkey = userPasskeyMapper.findByCredentialId(credentialIdBase64);
                if (passkey == null) {
                    return Optional.empty();
                }

                // 校验 userHandle 与凭证绑定用户一致，避免 userless 流程中篡改 userHandle 造成账号串用
                ByteArray expectedUserHandle = new ByteArray(passkey.getUserId().toString().getBytes());
                if (!Arrays.equals(userHandle.getBytes(), expectedUserHandle.getBytes())) {
                    log.warn("userHandle 与凭证不匹配，credentialId: {}，expectedUserHandle: {}",
                            credentialIdBase64, expectedUserHandle.getBase64Url());
                    return Optional.empty();
                }

                return Optional.of(RegisteredCredential.builder()
                        .credentialId(credentialId)
                        .userHandle(expectedUserHandle)
                        .publicKeyCose(new ByteArray(passkey.getPublicKeyCose()))
                        .signatureCount(passkey.getSignCount())
                        .build());
            }

            @Override
            public Set<RegisteredCredential> lookupAll(ByteArray credentialId) {
                String credentialIdBase64 = credentialId.getBase64Url();
                UserPasskey passkey = userPasskeyMapper.findByCredentialId(credentialIdBase64);
                if (passkey == null) {
                    return Collections.emptySet();
                }
                ByteArray userHandle = new ByteArray(passkey.getUserId().toString().getBytes());
                return Set.of(RegisteredCredential.builder()
                        .credentialId(credentialId)
                        .userHandle(userHandle)
                        .publicKeyCose(new ByteArray(passkey.getPublicKeyCose()))
                        .signatureCount(passkey.getSignCount())
                        .build());
            }
        };
    }

    /**
     * 解析传输方式字符串为枚举集合
     */
    private Set<AuthenticatorTransport> parseTransports(String transportsStr) {
        if (transportsStr == null || transportsStr.isEmpty()) {
            return Collections.emptySet();
        }
        return Arrays.stream(transportsStr.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return AuthenticatorTransport.of(s);
                    } catch (Exception e) {
                        log.warn("未知的传输方式: {}", s);
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    // ========== Challenge 缓存管理 ==========

    /**
     * 缓存注册 Challenge
     */
    public void cacheRegistrationChallenge(PublicKeyCredentialCreationOptions options) {
        String challengeKey = options.getChallenge().getBase64Url();
        registrationChallengeCache.put(challengeKey, options);
        log.debug("缓存注册 Challenge: {}", challengeKey);
    }

    /**
     * 获取并移除注册 Challenge（原子操作，防止并发重复消费）
     *
     * @param   challengeBase64Url
     *          Challenge 的 Base64URL 编码
     *
     * @return  缓存的注册选项，如果不存在或已被消费则返回空
     */
    public synchronized Optional<PublicKeyCredentialCreationOptions> getAndRemoveRegistrationChallenge(String challengeBase64Url) {
        PublicKeyCredentialCreationOptions options = registrationChallengeCache.get(challengeBase64Url);
        if (options != null) {
            registrationChallengeCache.remove(challengeBase64Url);
            log.debug("获取并移除注册 Challenge: {}", LogSanitizer.maskToken(challengeBase64Url));
        }
        return Optional.ofNullable(options);
    }

    /**
     * 缓存认证 Challenge
     */
    public void cacheAssertionChallenge(AssertionRequest request) {
        String challengeKey = request.getPublicKeyCredentialRequestOptions().getChallenge().getBase64Url();
        assertionChallengeCache.put(challengeKey, request);
        log.debug("缓存认证 Challenge: {}", challengeKey);
    }

    /**
     * 获取并移除认证 Challenge（原子操作，防止并发重复消费）
     *
     * @param   challengeBase64Url
     *          Challenge 的 Base64URL 编码
     *
     * @return  缓存的认证请求，如果不存在或已被消费则返回空
     */
    public synchronized Optional<AssertionRequest> getAndRemoveAssertionChallenge(String challengeBase64Url) {
        AssertionRequest request = assertionChallengeCache.get(challengeBase64Url);
        if (request != null) {
            assertionChallengeCache.remove(challengeBase64Url);
            log.debug("获取并移除认证 Challenge: {}", LogSanitizer.maskToken(challengeBase64Url));
        }
        return Optional.ofNullable(request);
    }

}