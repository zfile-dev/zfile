package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.StrUtil;
import tools.jackson.databind.JsonNode;
import com.nimbusds.jose.Algorithm;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.Ed25519Verifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyOperation;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.OctetKeyPair;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.identity.SsoTokenResponse;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.stereotype.Service;

import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.LinkedHashMap;

/**
 * OpenID Connect 外部身份认证服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OidcIdentityService implements ExternalIdentityService {

    private static final long CLOCK_SKEW_SECONDS = 60;

    private static final Set<String> ALLOWED_ALGORITHMS = Set.of(
            "RS256", "RS384", "RS512", "PS256", "PS384", "PS512",
            "ES256", "ES384", "ES512", "EdDSA"
    );

    private final SsoTokenExchangeService tokenExchangeService;

    private final SsoOAuthClient ssoOAuthClient;

    private final ExternalIdentityFieldExtractor fieldExtractor;

    private final Clock clock;

    /**
     * 返回 OIDC 协议类型。
     *
     * @return  OIDC 协议类型
     */
    @Override
    public SsoProtocolType protocolType() {
        return SsoProtocolType.OIDC;
    }

    @Override
    public SsoTestResult authenticateDebug(SsoConfig config, SsoAuthorizationTransaction transaction,
                                           String code, String redirectUri) {
        AuthResult result = authenticateWithRaw(config, transaction, code, redirectUri);
        LinkedHashMap<String, Object> raw = new LinkedHashMap<>();
        raw.put("id_token_claims", result.claims());
        if (result.userInfo() != null) raw.put("userinfo", result.userInfo());
        return new SsoTestResult(result.identity(), result.displaySource(), raw);
    }

    private AuthResult authenticateWithRaw(SsoConfig config, SsoAuthorizationTransaction transaction,
                                           String code, String redirectUri) {
        SsoTokenResponse token = tokenExchangeService.exchange(config, transaction, code, redirectUri);
        if (StrUtil.isBlank(token.idToken())) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "Token 响应缺少 ID Token, 请检查配置");
        }

        JWTClaimsSet claims = verifyIdToken(config, transaction, token.idToken());
        JsonNode claimsNode = JsonUtil.toJsonNode(claims.getClaims());
        JsonNode profileNode = loadUserInfo(config, token.accessToken(), claims.getSubject());
        JsonNode displaySource = profileNode == null ? claimsNode : profileNode;

        ExternalIdentity identity = new ExternalIdentity(
                config.getId(),
                config.getProvider(),
                protocolType(),
                claims.getIssuer(),
                claims.getSubject(),
                fieldExtractor.display(displaySource, config.getUsernameField()),
                fieldExtractor.display(displaySource, config.getEmailField()),
                fieldExtractor.display(displaySource, config.getDisplayNameField()),
                fieldExtractor.avatar(displaySource, config.getAvatarField())
        );
        return new AuthResult(identity, claimsNode, profileNode);
    }

    private record AuthResult(ExternalIdentity identity, JsonNode claims, JsonNode userInfo) {
        private JsonNode displaySource() {
            return userInfo != null ? userInfo : claims;
        }
    }

    private JWTClaimsSet verifyIdToken(SsoConfig config, SsoAuthorizationTransaction transaction, String idToken) {
        try {
            SignedJWT signedJwt = SignedJWT.parse(idToken);
            JWSAlgorithm algorithm = signedJwt.getHeader().getAlgorithm();
            if (algorithm == null || !ALLOWED_ALGORITHMS.contains(algorithm.getName())) {
                throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
            }
            JWKSet jwkSet = loadJwkSet(config);
            if (!verifySignature(signedJwt, jwkSet)) {
                throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
            }

            JWTClaimsSet claims = signedJwt.getJWTClaimsSet();
            validateClaims(config, transaction, claims);
            return claims;
        } catch (ParseException | JOSEException e) {
            log.warn("OIDC ID Token 验证失败, provider: {}, reason: {}",
                    config.getProvider(), e.getClass().getSimpleName());
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID, e);
        }
    }

    private JWKSet loadJwkSet(SsoConfig config) {
        ResponseEntity<String> response;
        try {
            response = ssoOAuthClient.requestDocument(config.getJwksUrl());
        } catch (RestClientResponseException e) {
            throw jwkSetRequestFailed(config, e.getStatusCode().value(), e);
        }
        if (!response.getStatusCode().is2xxSuccessful() || StrUtil.isBlank(response.getBody())) {
            throw jwkSetRequestFailed(config, response.getStatusCode().value(), null);
        }
        try {
            return JWKSet.parse(response.getBody());
        } catch (ParseException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "解析 OIDC JWK Set 失败, 请检查配置", e);
        }
    }

    private ErrorPageBizException jwkSetRequestFailed(SsoConfig config, int status, Throwable cause) {
        log.warn("OIDC JWK Set 请求失败, provider: {}, status: {}", config.getProvider(), status);
        return new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "获取 OIDC JWK Set 失败: " + status + ", 请检查配置", cause);
    }

    private boolean verifySignature(SignedJWT signedJwt, JWKSet jwkSet) throws JOSEException {
        String keyId = signedJwt.getHeader().getKeyID();
        Algorithm algorithm = signedJwt.getHeader().getAlgorithm();
        for (JWK jwk : jwkSet.getKeys()) {
            if (StringUtils.isNotBlank(keyId) && !Objects.equals(keyId, jwk.getKeyID())) {
                continue;
            }
            if (jwk.getAlgorithm() != null && !jwk.getAlgorithm().equals(algorithm)) {
                continue;
            }
            if (jwk.getKeyUse() != null && !KeyUse.SIGNATURE.equals(jwk.getKeyUse())) {
                continue;
            }
            if (jwk.getKeyOperations() != null && !jwk.getKeyOperations().isEmpty()
                    && !jwk.getKeyOperations().contains(KeyOperation.VERIFY)) {
                continue;
            }
            JWSVerifier verifier = createVerifier(signedJwt.getHeader().getAlgorithm(), jwk);
            if (verifier != null && signedJwt.verify(verifier)) {
                return true;
            }
        }
        return false;
    }

    private JWSVerifier createVerifier(JWSAlgorithm algorithm, JWK jwk) throws JOSEException {
        String name = algorithm.getName();
        if ((name.startsWith("RS") || name.startsWith("PS")) && jwk instanceof RSAKey rsaKey) {
            return new RSASSAVerifier(rsaKey.toRSAPublicKey());
        }
        if (name.startsWith("ES") && jwk instanceof ECKey ecKey) {
            return new ECDSAVerifier(ecKey.toECPublicKey());
        }
        if ("EdDSA".equals(name) && jwk instanceof OctetKeyPair octetKeyPair) {
            return new Ed25519Verifier(octetKeyPair);
        }
        return null;
    }

    private void validateClaims(SsoConfig config, SsoAuthorizationTransaction transaction, JWTClaimsSet claims)
            throws ParseException {
        Instant now = Instant.now(clock);
        if (!Objects.equals(config.getIssuer(), claims.getIssuer())
                || StringUtils.isBlank(claims.getSubject())
                || claims.getSubject().length() > 512) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        List<String> audience = claims.getAudience();
        if (audience == null || !audience.contains(config.getClientId())) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        if (audience.size() > 1 && !Objects.equals(config.getClientId(), claims.getStringClaim("azp"))) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        if (claims.getExpirationTime() == null
                || !claims.getExpirationTime().toInstant().isAfter(now.minusSeconds(CLOCK_SKEW_SECONDS))) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        if (claims.getIssueTime() == null
                || claims.getIssueTime().toInstant().isAfter(now.plusSeconds(CLOCK_SKEW_SECONDS))) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        if (!Objects.equals(transaction.nonce(), claims.getStringClaim("nonce"))) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
    }

    private JsonNode loadUserInfo(SsoConfig config, String accessToken, String expectedSubject) {
        if (StringUtils.isBlank(config.getUserInfoUrl())) {
            return null;
        }
        ResponseEntity<String> response;
        try {
            response = ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), accessToken);
        } catch (RestClientResponseException e) {
            throw userInfoRequestFailed(config, e.getStatusCode().value(), e.getResponseBodyAsString(), e);
        }
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw userInfoRequestFailed(config, response.getStatusCode().value(), response.getBody(), null);
        }
        JsonNode userInfo;
        try {
            userInfo = JsonUtil.parseNode(response.getBody());
        } catch (RuntimeException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "解析第三方用户信息失败, 请检查配置", e);
        }
        String userInfoSubject = fieldExtractor.subject(userInfo, "sub");
        if (!Objects.equals(expectedSubject, userInfoSubject)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        return userInfo;
    }

    private ErrorPageBizException userInfoRequestFailed(SsoConfig config, int status, String body, Throwable cause) {
        log.warn("OIDC UserInfo 请求失败, provider: {}, status: {}, responseLength: {}",
                config.getProvider(), status, body == null ? 0 : body.length());
        return new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "从单点登录服务商获取用户信息失败: " + status + ", 请检查配置", cause);
    }

}