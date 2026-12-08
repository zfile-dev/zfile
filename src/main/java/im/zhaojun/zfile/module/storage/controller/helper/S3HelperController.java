package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.core.util.XmlUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.storage.model.dto.ZFileCORSRule;
import im.zhaojun.zfile.module.storage.model.request.GetS3BucketListRequest;
import im.zhaojun.zfile.module.storage.model.request.GetS3CorsListRequest;
import im.zhaojun.zfile.module.storage.model.result.S3BucketNameResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.support.S3ListBucketsXmlCapturingInterceptor;
import im.zhaojun.zfile.module.storage.support.S3ProxyHttpClients;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Bucket;
import software.amazon.awssdk.services.s3.model.CORSRule;
import software.amazon.awssdk.services.s3.model.GetBucketCorsResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.net.URI;
import java.sql.Date;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * S3 工具辅助
 *
 * @author zhaojun
 */
@Tag(name = "S3 工具辅助模块")
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/tools/s3")
@RequiredArgsConstructor
public class S3HelperController {

    private final NetworkProxyService networkProxyService;

    @PostMapping("/getBuckets")
    @DemoDisable
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取 S3 存储器列表")
    public AjaxJson<List<S3BucketNameResult>> getBucketNames(@Valid @RequestBody GetS3BucketListRequest getS3BucketListRequest) {
        List<S3BucketNameResult> bucketNameList;
        // 捕获 listBuckets 原始 XML 以解析各 bucket 真实区域(有状态, 每次列举新建独立实例)
        S3ListBucketsXmlCapturingInterceptor xmlCapturingInterceptor = new S3ListBucketsXmlCapturingInterceptor();
        S3Client s3Client = null;
        try {
            s3Client = buildS3Client(
                    getS3BucketListRequest.getAccessKey(),
                    getS3BucketListRequest.getSecretKey(),
                    getS3BucketListRequest.getEndPoint(),
                    getS3BucketListRequest.getEndPointScheme(),
                    getS3BucketListRequest.getRegion(),
                    getS3BucketListRequest.getPathStyle(),
                    getS3BucketListRequest.getProxyId(),
                    xmlCapturingInterceptor);
            List<Bucket> buckets = s3Client.listBuckets().buckets();
            // 从原始 XML 解析 bucket -> 区域; AWS 用 <BucketRegion>(SDK 已映射), COS/OSS/OBS 用 <Location>(SDK 丢弃)
            Map<String, String> bucketRegionMap = parseBucketRegions(xmlCapturingInterceptor.getResponseXml());
            bucketNameList = buckets.stream()
                    .map(bucket -> new S3BucketNameResult(
                            bucket.name(),
                            Date.from(bucket.creationDate()),
                            resolveBucketRegion(bucket, bucketRegionMap)))
                    .collect(Collectors.toList());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new SystemException("S3 工具辅助模块获取 Bucket 列表失败: " + e.getMessage(), e);
        } finally {
            closeQuietly(s3Client);
        }

        return AjaxJson.getSuccessData(bucketNameList);
    }

    @PostMapping("/getCorsConfig")
    @DemoDisable
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取 S3 跨域设置")
    public AjaxJson<List<ZFileCORSRule>> getCorsConfig(@Valid @RequestBody GetS3CorsListRequest getS3CorsListRequest) {
        String bucketName = getS3CorsListRequest.getBucketName();

        S3Client s3Client = null;
        try {
            s3Client = buildS3Client(
                    getS3CorsListRequest.getAccessKey(),
                    getS3CorsListRequest.getSecretKey(),
                    getS3CorsListRequest.getEndPoint(),
                    getS3CorsListRequest.getEndPointScheme(),
                    getS3CorsListRequest.getRegion(),
                    getS3CorsListRequest.getPathStyle(),
                    getS3CorsListRequest.getProxyId());
            GetBucketCorsResponse getBucketCorsResponse = s3Client.getBucketCors(builder -> builder.bucket(bucketName));
            List<CORSRule> rules = getBucketCorsResponse.corsRules();
            List<ZFileCORSRule> rulesList = ZFileCORSRule.fromCORSRule(rules);
            return AjaxJson.getSuccessData(rulesList);
        } catch (S3Exception s3Exception) {
            if (s3Exception.statusCode() == 404) {
                return AjaxJson.getSuccessData(Collections.emptyList());
            } else {
                throw new SystemException("获取跨域设置失败: " + s3Exception.getMessage(), s3Exception);
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new SystemException("自动获取跨域设置失败: " + e.getMessage(), e);
        } finally {
            closeQuietly(s3Client);
        }

    }

    /**
     * 构建临时 S3 客户端，超时与拦截器配置与存储源客户端相同，经指定的网络出站代理访问。
     *
     * @param   accessKey
     *          访问密钥 ID
     * @param   secretKey
     *          访问密钥
     * @param   endPoint
     *          S3 接入点
     * @param   endPointScheme
     *          接入点未包含协议时使用的协议
     * @param   region
     *          区域, 为空时尝试从 endpoint 推断, 仍为空则默认 us-east-1
     * @param   pathStyle
     *          域名风格，path-style 为路径风格
     * @param   proxyId
     *          网络出站代理 ID, 可空
     * @param   extraInterceptors
     *          额外的执行拦截器, 可空; 用于按调用场景附加 (如捕获 listBuckets 原始 XML)
     * @return  构建好的 S3 客户端
     */
    private S3Client buildS3Client(String accessKey, String secretKey, String endPoint, String endPointScheme, String region, String pathStyle, Integer proxyId, ExecutionInterceptor... extraInterceptors) {
        if (!UrlUtils.hasScheme(endPoint)) {
            endPoint = endPointScheme + "://" + endPoint;
        }

        if (StringUtils.isEmpty(region)) {
            region = AbstractS3BaseFileService.deriveRegionFromEndpoint(endPoint);
        }

        if (StringUtils.isEmpty(region)) {
            region = "us-east-1";
        }

        StaticCredentialsProvider credentialsProvider = StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        return AbstractS3BaseFileService.s3ClientBuilder(
                        S3ProxyHttpClients.builder(networkProxyService.resolveProxyConfig(proxyId)), extraInterceptors)
                .region(Region.of(region))
                .endpointOverride(URI.create(endPoint))
                .forcePathStyle("path-style".equals(pathStyle))
                .credentialsProvider(credentialsProvider)
                .build();
    }

    /**
     * 从 listBuckets 原始响应 XML 解析每个 bucket 所属区域.
     * AWS 区域在 {@code <BucketRegion>}, COS/OSS/OBS 等在 {@code <Location>}; 解析失败静默返回空表, 不影响 bucket 列表.
     *
     * @param   responseXml
     *          listBuckets 原始响应 XML, 可空
     * @return  bucket 名称 -> 所属区域 的映射, 解析不到时为空表
     */
    private Map<String, String> parseBucketRegions(String responseXml) {
        Map<String, String> bucketRegionMap = new HashMap<>();
        if (StringUtils.isEmpty(responseXml)) {
            return bucketRegionMap;
        }
        try {
            Document document = XmlUtil.parseXml(responseXml);
            NodeList bucketNodes = document.getElementsByTagName("Bucket");
            for (int i = 0; i < bucketNodes.getLength(); i++) {
                Node bucketNode = bucketNodes.item(i);
                if (!(bucketNode instanceof Element bucketElement)) {
                    continue;
                }
                String name = getChildElementText(bucketElement, "Name");
                // AWS 用 <BucketRegion>, COS/OSS/OBS 等用 <Location>
                String region = getChildElementText(bucketElement, "BucketRegion");
                if (StringUtils.isEmpty(region)) {
                    region = getChildElementText(bucketElement, "Location");
                }
                if (StringUtils.isNotEmpty(name) && StringUtils.isNotEmpty(region)) {
                    bucketRegionMap.put(name, region);
                }
            }
        } catch (Exception e) {
            // 解析失败静默降级: 不带区域信息, 不影响 bucket 列表本身
        }
        return bucketRegionMap;
    }

    /**
     * 取 bucket 所属区域: 优先用 SDK 已映射的 {@code <BucketRegion>}(AWS), 缺失时回退原始 XML 解析出的 {@code <Location>}.
     *
     * @param   bucket
     *          listBuckets 返回的 bucket
     * @param   bucketRegionMap
     *          从原始 XML 解析出的 bucket -> 区域 映射
     * @return  bucket 所属区域, 取不到时返回 null
     */
    private String resolveBucketRegion(Bucket bucket, Map<String, String> bucketRegionMap) {
        if (StringUtils.isNotEmpty(bucket.bucketRegion())) {
            return bucket.bucketRegion();
        }
        return bucketRegionMap.get(bucket.name());
    }

    /**
     * 获取指定元素下首个匹配子元素的文本内容 (去除首尾空白).
     *
     * @param   parent
     *          父元素
     * @param   tagName
     *          子元素标签名
     * @return  子元素文本, 不存在或为空时返回 null
     */
    private String getChildElementText(Element parent, String tagName) {
        NodeList nodes = parent.getElementsByTagName(tagName);
        if (nodes.getLength() == 0) {
            return null;
        }
        String text = nodes.item(0).getTextContent();
        if (text == null) {
            return null;
        }
        text = text.trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 静默关闭 S3 客户端, 忽略关闭过程中的异常.
     *
     * @param   s3Client
     *          待关闭的 S3 客户端, 可空
     */
    private void closeQuietly(S3Client s3Client) {
        if (s3Client != null) {
            try {
                s3Client.close();
            } catch (Exception e) {
                // ignore
            }
        }
    }

}