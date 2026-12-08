package im.zhaojun.zfile.module.storage.controller.helper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.support.BaiduNetdiskApiSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientResponseException;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 百度网盘分片上传工具。
 * 协议参考：https://pan.baidu.com/union/doc/3ksg0s9ye
 *
 * @author zhaojun
 */
@Slf4j
public class BaiduNetdiskUploadUtils {

    private static final String PRECREATE_URL = "https://pan.baidu.com/rest/2.0/xpan/file?method=precreate";

    private static final String CREATE_URL = "https://pan.baidu.com/rest/2.0/xpan/file?method=create";

    /**
     * 上传/下载默认域名, locateupload 失败时的回退上传域名.
     */
    private static final String UPLOAD_FALLBACK_DOMAIN = "https://d.pcs.baidu.com";

    private static final String LOCATE_UPLOAD_PATH = "/rest/2.0/pcs/file";

    private static final String SUPERFILE_PATH = "/rest/2.0/pcs/superfile2";

    /**
     * locateupload 接口固定 appid.
     */
    private static final String LOCATE_UPLOAD_APP_ID = "250528";

    /**
     * 命名策略: 3 表示 path 冲突时覆盖.
     */
    private static final int RTYPE_OVERWRITE = 3;

    /**
     * precreate 返回 return_type=2 表示秒传命中, 文件已直接创建完成.
     */
    public static final int RETURN_TYPE_RAPID_UPLOAD = 2;

    /**
     * 普通用户(vip_type=0)分片大小: 固定 4MB.
     */
    public static final long SLICE_SIZE_4MB = 4L * 1024 * 1024;

    /**
     * 普通会员(vip_type=1)分片大小上限: 16MB.
     */
    public static final long SLICE_SIZE_16MB = 16L * 1024 * 1024;

    /**
     * 超级会员(vip_type=2)分片大小上限: 32MB.
     */
    public static final long SLICE_SIZE_32MB = 32L * 1024 * 1024;

    /**
     * slice-md5 取文件前 256KB 计算(文件不足 256KB 时即整文件 md5).
     */
    public static final int SLICE_MD5_BYTES = 256 * 1024;

    /**
     * 官方分片数量上限.
     */
    public static final int MAX_SLICE_COUNT = 1024;

    /**
     * 上传文件到百度网盘, 自动适应秒传与分片上传场景.
     *
     * @param   file
     *          要上传的本地临时文件
     *
     * @param   fullPath
     *          云端目标绝对路径(已拼好 basePath 与用户根目录)
     *
     * @param   vipType
     *          会员类型(0 普通用户/1 普通会员/2 超级会员), 决定分片大小
     *
     * @param   accessTokenSupplier
     *          访问令牌提供者, 使用 supplier 以防上传过程中令牌过期
     */
    public static void uploadFile(File file, String fullPath, Integer vipType, Supplier<String> accessTokenSupplier) throws Exception {
        long sliceSize = getSliceSizeByVipType(vipType);
        // 分片数由文件大小直接得出，先于读取文件计算摘要判断，避免读完整个大文件后才被拒绝
        long sliceCount = (file.length() + sliceSize - 1) / sliceSize;
        if (sliceCount > MAX_SLICE_COUNT) {
            throw new BizException(ErrorCode.BIZ_UPLOAD_FILE_SIZE_EXCEED, "文件超出百度网盘分片数量限制(" + MAX_SLICE_COUNT + " 片 × "
                    + (sliceSize / 1024 / 1024) + "MB), 无法上传: " + fullPath);
        }
        UploadDigest digest = calculateDigest(file, sliceSize);
        String blockListJson = JsonUtil.toJson(digest.blockList());

        RestClientHandle restClientHandle = RestClientSupport.createHandle();

        // 1. precreate: content-md5 + slice-md5 触发服务端秒传判定, return_type=2 即秒传命中直接结束
        ObjectNode precreateResponse = precreate(restClientHandle, file, fullPath, blockListJson, digest, accessTokenSupplier);
        if (precreateResponse.path("return_type").asInt(0) == RETURN_TYPE_RAPID_UPLOAD) {
            log.info("文件 {} 命中百度网盘秒传", fullPath);
            return;
        }
        String uploadId = precreateResponse.path("uploadid").asText("");
        if (StringUtils.isEmpty(uploadId)) {
            throw new SystemException("百度网盘预上传(precreate)未返回 uploadid");
        }

        // 2. locateupload 获取上传域名, 失败回退默认域名
        String uploadDomain = locateUploadDomain(restClientHandle, fullPath, uploadId, accessTokenSupplier);

        // 3. superfile2 按 precreate 返回的待传分片序号顺序上传分片
        List<Integer> pendingSeqList = parsePendingSeqList(precreateResponse);
        try (RandomAccessFile randomAccessFile = new RandomAccessFile(file, "r")) {
            for (Integer partseq : pendingSeqList) {
                byte[] sliceBytes = readSlice(randomAccessFile, partseq, sliceSize, file.length());
                uploadSlice(restClientHandle, uploadDomain, fullPath, uploadId, partseq,
                        sliceBytes, digest.blockList().get(partseq), accessTokenSupplier);
            }
        }

        // 4. create 合并创建文件, 参数须与 precreate 一致
        create(restClientHandle, file, fullPath, blockListJson, uploadId, accessTokenSupplier);
        log.info("文件 {} 上传百度网盘成功, 分片数: {}", fullPath, digest.blockList().size());
    }

    /**
     * 根据会员类型选择分片大小: 0 普通用户固定 4MB, 1 普通会员 16MB, 2 超级会员 32MB.
     * 未知类型按普通用户处理(4MB 对任何账号都合法).
     *
     * @param   vipType
     *          会员类型
     *
     * @return  分片大小(字节)
     */
    public static long getSliceSizeByVipType(Integer vipType) {
        if (vipType == null) {
            return SLICE_SIZE_4MB;
        }
        return switch (vipType) {
            case 1 -> SLICE_SIZE_16MB;
            case 2 -> SLICE_SIZE_32MB;
            default -> SLICE_SIZE_4MB;
        };
    }

    /**
     * 单遍读取文件, 同时计算整文件 md5(content-md5)、各分片 md5(block_list)、前 256KB md5(slice-md5).
     *
     * @param   file
     *          本地文件, 大小须大于 0
     *
     * @param   sliceSize
     *          分片大小(字节)
     *
     * @return  上传摘要(md5 均为 32 位小写)
     *
     * @throws  IOException
     *          读取文件失败时抛出
     */
    public static UploadDigest calculateDigest(File file, long sliceSize) throws IOException {
        MessageDigest contentDigest = newMd5Digest();
        MessageDigest sliceDigest = newMd5Digest();
        MessageDigest blockDigest = newMd5Digest();
        List<String> blockList = new ArrayList<>();
        long totalRead = 0;
        long currentBlockBytes = 0;

        try (InputStream inputStream = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                contentDigest.update(buffer, 0, read);

                // slice-md5 仅取前 256KB
                if (totalRead < SLICE_MD5_BYTES) {
                    int sliceChunk = (int) Math.min(read, SLICE_MD5_BYTES - totalRead);
                    sliceDigest.update(buffer, 0, sliceChunk);
                }

                // 分片 md5: 按分片边界切割, 单次 read 可能跨分片
                int offset = 0;
                while (offset < read) {
                    int chunk = (int) Math.min(read - offset, sliceSize - currentBlockBytes);
                    blockDigest.update(buffer, offset, chunk);
                    currentBlockBytes += chunk;
                    offset += chunk;
                    if (currentBlockBytes == sliceSize) {
                        // digest() 会自动重置, 可继续用于下一分片
                        blockList.add(HexFormat.of().formatHex(blockDigest.digest()));
                        currentBlockBytes = 0;
                    }
                }
                totalRead += read;
            }
        }

        // 收尾尾片(不足整片)
        if (currentBlockBytes > 0 || blockList.isEmpty()) {
            blockList.add(HexFormat.of().formatHex(blockDigest.digest()));
        }

        return new UploadDigest(
                HexFormat.of().formatHex(contentDigest.digest()),
                HexFormat.of().formatHex(sliceDigest.digest()),
                List.copyOf(blockList));
    }

    /**
     * 解析从 0 开始的待上传分片序号；block_list 缺失、非数组或为空时返回 [0]。
     *
     * @param   precreateResponse
     *          precreate 接口响应
     *
     * @return  待上传分片序号列表
     */
    public static List<Integer> parsePendingSeqList(ObjectNode precreateResponse) {
        List<Integer> result = new ArrayList<>();
        JsonNode blockList = precreateResponse.get("block_list");
        if (blockList != null && blockList.isArray()) {
            for (JsonNode seq : blockList) {
                result.add(seq.asInt());
            }
        }
        if (result.isEmpty()) {
            result.add(0);
        }
        return result;
    }

    /**
     * 第一步: precreate 预上传, 携带 content-md5 + slice-md5 触发秒传判定.
     * https://pan.baidu.com/union/doc/3ksg0s9r7
     */
    private static ObjectNode precreate(RestClientHandle restClientHandle, File file, String fullPath,
                                        String blockListJson, UploadDigest digest, Supplier<String> accessTokenSupplier) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("path", fullPath);
        form.put("size", file.length());
        form.put("isdir", 0);
        form.put("autoinit", 1);
        form.put("rtype", RTYPE_OVERWRITE);
        form.put("block_list", blockListJson);
        form.put("content-md5", digest.contentMd5());
        form.put("slice-md5", digest.sliceMd5());
        return postForm(restClientHandle,
                RestClientSupport.toUri(PRECREATE_URL, Map.of("access_token", accessTokenSupplier.get())),
                form,
                "预上传(precreate)");
    }

    /**
     * 第二步: locateupload 获取上传域名, 任一异常回退默认域名 https://d.pcs.baidu.com.
     * https://pan.baidu.com/union/doc/Mlvw5hfnr
     */
    private static String locateUploadDomain(RestClientHandle restClientHandle, String fullPath, String uploadId,
                                             Supplier<String> accessTokenSupplier) {
        String responseBody = null;
        try {
            Map<String, Object> query = new LinkedHashMap<>();
            query.put("method", "locateupload");
            query.put("appid", LOCATE_UPLOAD_APP_ID);
            query.put("access_token", accessTokenSupplier.get());
            query.put("path", fullPath);
            query.put("uploadid", uploadId);
            query.put("upload_version", "2.0");
            responseBody = restClientHandle.getRestClient()
                    .get()
                    .uri(RestClientSupport.toUri(UPLOAD_FALLBACK_DOMAIN + LOCATE_UPLOAD_PATH, query))
                    .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                    .retrieve()
                    .body(String.class);
            ObjectNode response = JsonUtil.parseObjectNode(responseBody);
            JsonNode servers = response == null ? null : response.get("servers");
            if (servers != null && servers.isArray()) {
                for (JsonNode server : servers) {
                    String serverUrl = server.path("server").asText("");
                    if (serverUrl.startsWith("https://")) {
                        return StringUtils.trimEndSlashes(serverUrl);
                    }
                }
            }
            log.warn("百度网盘获取上传域名响应异常, 回退默认域名 {}, 响应摘要: {}",
                    UPLOAD_FALLBACK_DOMAIN, LogSanitizer.summarize(responseBody));
        } catch (Exception e) {
            log.warn("百度网盘获取上传域名失败, 回退默认域名 {}", UPLOAD_FALLBACK_DOMAIN, e);
        }
        return UPLOAD_FALLBACK_DOMAIN;
    }

    /**
     * 第三步: superfile2 上传单个分片(multipart 的 file 字段), 并校验响应 md5 与本地分片 md5 一致.
     * https://pan.baidu.com/union/doc/nksg0s9vi
     */
    private static void uploadSlice(RestClientHandle restClientHandle, String uploadDomain, String fullPath,
                                    String uploadId, int partseq, byte[] sliceBytes, String expectedMd5,
                                    Supplier<String> accessTokenSupplier) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("method", "upload");
        query.put("access_token", accessTokenSupplier.get());
        query.put("type", "tmpfile");
        query.put("path", fullPath);
        query.put("uploadid", uploadId);
        query.put("partseq", partseq);
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("file", new ByteArrayResource(sliceBytes) {

            @Override
            public String getFilename() {
                return "file";
            }

        });

        String responseBody;
        try {
            responseBody = restClientHandle.getRestClient()
                    .post()
                    .uri(RestClientSupport.toUri(uploadDomain + SUPERFILE_PATH, query))
                    .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            throw new SystemException("百度网盘分片上传失败, partseq: " + partseq + ", 状态码: " + e.getStatusCode().value()
                    + ", 响应摘要: " + LogSanitizer.summarize(e.getResponseBodyAsString()), e);
        }

        ObjectNode response = parseJsonBody(responseBody, "百度网盘分片上传响应解析失败, partseq: " + partseq);
        String returnedMd5 = response == null ? null : response.path("md5").asText(null);
        if (returnedMd5 == null) {
            throw new SystemException("百度网盘分片上传响应异常, partseq: " + partseq
                    + ", 响应摘要: " + LogSanitizer.summarize(responseBody));
        }
        if (!returnedMd5.equalsIgnoreCase(expectedMd5)) {
            throw new SystemException("百度网盘分片上传 md5 校验不一致, partseq: " + partseq);
        }
    }

    /**
     * 第四步: create 合并创建文件, path/size/isdir/rtype/block_list 必须与 precreate 一致.
     * https://pan.baidu.com/union/doc/rksg0sa17
     */
    private static void create(RestClientHandle restClientHandle, File file, String fullPath, String blockListJson,
                               String uploadId, Supplier<String> accessTokenSupplier) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("path", fullPath);
        form.put("size", file.length());
        form.put("isdir", 0);
        form.put("rtype", RTYPE_OVERWRITE);
        form.put("uploadid", uploadId);
        form.put("block_list", blockListJson);
        postForm(restClientHandle,
                RestClientSupport.toUri(CREATE_URL, Map.of("access_token", accessTokenSupplier.get())),
                form,
                "合并创建(create)");
    }

    /**
     * 发送表单 POST 请求并按 errno 校验响应.
     */
    private static ObjectNode postForm(RestClientHandle restClientHandle, URI uri,
                                       Map<String, Object> form, String scene) {
        String responseBody;
        try {
            responseBody = restClientHandle.getRestClient()
                    .post()
                    .uri(uri)
                    .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(RestClientSupport.toFormData(form))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            throw new SystemException("百度网盘" + scene + "请求失败, 状态码: " + e.getStatusCode().value()
                    + ", 响应摘要: " + LogSanitizer.summarize(e.getResponseBodyAsString()), e);
        }
        ObjectNode response = parseJsonBody(responseBody, "百度网盘" + scene + "响应解析失败");
        if (response == null) {
            throw new SystemException("百度网盘" + scene + "响应解析失败, 响应摘要: " + LogSanitizer.summarize(responseBody));
        }
        BaiduNetdiskApiSupport.checkResponse(response);
        return response;
    }

    /**
     * 解析 HTTP 2xx 响应体: 空响应体返回 null, 网关错误页等非 JSON 内容以带响应摘要与解析异常的 SystemException 抛出.
     */
    private static ObjectNode parseJsonBody(String responseBody, String failureMessage) {
        try {
            return JsonUtil.parseObjectNode(responseBody);
        } catch (RuntimeException e) {
            throw new SystemException(failureMessage + ", 响应摘要: " + LogSanitizer.summarize(responseBody), e);
        }
    }

    /**
     * 从文件中读取指定序号的分片内容.
     */
    private static byte[] readSlice(RandomAccessFile randomAccessFile, int partseq, long sliceSize, long fileLength) throws IOException {
        long start = partseq * sliceSize;
        int length = (int) Math.min(sliceSize, fileLength - start);
        if (length <= 0) {
            throw new SystemException("百度网盘分片序号越界, partseq: " + partseq);
        }
        byte[] bytes = new byte[length];
        randomAccessFile.seek(start);
        randomAccessFile.readFully(bytes);
        return bytes;
    }

    private static MessageDigest newMd5Digest() {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new SystemException("当前运行环境不支持 MD5 摘要算法", e);
        }
    }

    /**
     * 上传摘要: 整文件 md5、前 256KB md5、各分片 md5 列表(均为 32 位小写).
     *
     * @param   contentMd5
     *          整文件 md5
     *
     * @param   sliceMd5
     *          前 256KB md5(文件不足 256KB 时即整文件 md5)
     *
     * @param   blockList
     *          各分片 md5 列表(按分片序号排列)
     */
    public record UploadDigest(String contentMd5, String sliceMd5, List<String> blockList) {
    }

}