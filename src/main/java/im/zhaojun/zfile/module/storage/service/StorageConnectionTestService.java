package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import im.zhaojun.zfile.module.storage.model.result.StoragePathItemResult;
import im.zhaojun.zfile.module.storage.model.result.TestStorageConnectionResult;
import im.zhaojun.zfile.module.storage.model.result.WebdavCopyCapabilityResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.FilenameEncodingDetectable;
import im.zhaojun.zfile.module.storage.service.base.RefreshTokenService;
import im.zhaojun.zfile.module.storage.service.impl.WebdavServiceImpl;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * 使用表单参数测试存储源连接、浏览临时目录、探测复制能力或检测文件名编码。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class StorageConnectionTestService {

    @Resource
    private ZFileProperties zFileProperties;

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    /**
     * 测试存储源连接是否成功.
     *
     * @param   type
     *          存储源类型
     *
     * @param   storageSourceAllParam
     *          存储源所有参数(尚未保存)
     *
     * @return  连接测试结果(成功/失败 + 耗时)
     */
    public TestStorageConnectionResult testConnection(StorageTypeEnum type, StorageSourceAllParamDTO storageSourceAllParam) {
        checkPrecondition(type, storageSourceAllParam);

        long start = System.currentTimeMillis();
        try {
            // 参数转换(含必填校验)也纳入 try: 必填缺失等失败统一返回 success=false, 与"测试连接失败"语义一致
            int tempStorageId = StorageSourceContext.nextTempStorageId();
            List<StorageSourceConfig> configList =
                    storageSourceConfigService.storageSourceAllParamToConfigList(tempStorageId, type, storageSourceAllParam);
            StorageSourceContext.listFileWithTempConfig(type, configList, StringUtils.SLASH, tempStorageId);
            return TestStorageConnectionResult.ok(System.currentTimeMillis() - start);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            var result = TestStorageConnectionResult.fail(ExceptionMessageUtils.rootCauseSummary(e), cost);
            log.warn("存储源连接测试失败, type: {}, reason: {}", type, result.getMessage());
            return result;
        }
    }

    /**
     * 测试已保存存储源连接；尝试刷新并回填令牌后，使用表单参数连接。
     *
     * @param   storageId
     *          已保存存储源 ID, 用于触发 token 刷新并读取最新 token
     *
     * @param   type
     *          存储源类型
     *
     * @param   storageSourceAllParam
     *          存储源所有参数(表单当前值, 其 token 字段将被库中最新值覆盖)
     *
     * @return  连接测试结果(成功/失败 + 耗时)
     */
    public TestStorageConnectionResult testConnectionForEdit(Integer storageId, StorageTypeEnum type,
                                                             StorageSourceAllParamDTO storageSourceAllParam) {
        checkPrecondition(type, storageSourceAllParam);
        refreshAndOverrideToken(storageId, storageSourceAllParam);
        return testConnection(type, storageSourceAllParam);
    }

    /**
     * 使用未保存的 WebDAV 参数探测跨目录文件复制能力.
     *
     * @param   type
     *          存储源类型，必须为 WebDAV
     * @param   storageSourceAllParam
     *          存储源所有参数
     * @return  WebDAV 文件复制能力探测结果
     */
    public WebdavCopyCapabilityResult probeWebdavCopyCapability(StorageTypeEnum type,
            StorageSourceAllParamDTO storageSourceAllParam) {
        checkPrecondition(type, storageSourceAllParam);
        if (type != StorageTypeEnum.WEBDAV) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "仅 WebDAV 存储源支持文件复制能力探测");
        }

        long start = System.currentTimeMillis();
        int tempStorageId = StorageSourceContext.nextTempStorageId();
        try {
            List<StorageSourceConfig> configList = storageSourceConfigService.storageSourceAllParamToConfigList(
                    tempStorageId, type, storageSourceAllParam);
            return StorageSourceContext.executeWithTempConfig(type, configList, tempStorageId, service -> {
                if (!(service instanceof WebdavServiceImpl webdavService)) {
                    throw new IllegalStateException("WebDAV 存储源 Service 类型不匹配");
                }
                return webdavService.probeCopyCapability();
            });
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("WebDAV 文件复制能力探测失败, reason: {}", reason);
            WebdavCopyCapabilityResult result = new WebdavCopyCapabilityResult();
            result.setSuccess(false);
            result.setCleanupSuccess(true);
            result.setMessage("探测失败: " + reason);
            result.setCostMs(System.currentTimeMillis() - start);
            return result;
        }
    }

    /**
     * 使用已保存 WebDAV 存储源的当前表单参数探测跨目录文件复制能力.
     *
     * @param   storageId
     *          已保存存储源 ID
     * @param   type
     *          存储源类型
     * @param   storageSourceAllParam
     *          存储源所有参数
     * @return  WebDAV 文件复制能力探测结果
     */
    public WebdavCopyCapabilityResult probeWebdavCopyCapabilityForEdit(Integer storageId, StorageTypeEnum type,
            StorageSourceAllParamDTO storageSourceAllParam) {
        checkPrecondition(type, storageSourceAllParam);
        refreshAndOverrideToken(storageId, storageSourceAllParam);
        return probeWebdavCopyCapability(type, storageSourceAllParam);
    }

    /**
     * 使用表单参数连接 FTP 或 SFTP 服务器，检测文件名使用的编码。连接或读取失败时返回失败结果。
     *
     * @param   type
     *          存储源类型，必须支持文件名编码检测
     * @param   storageSourceAllParam
     *          存储源所有参数
     * @return  文件名编码检测结果
     */
    public FilenameEncodingDetectResult detectFilenameEncoding(StorageTypeEnum type,
            StorageSourceAllParamDTO storageSourceAllParam) {
        checkPrecondition(type, storageSourceAllParam);
        if (!(StorageSourceContext.getByStorageTypeEnum(type) instanceof FilenameEncodingDetectable)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "仅 FTP 和 SFTP 存储源支持文件名编码检测");
        }

        long start = System.currentTimeMillis();
        int tempStorageId = StorageSourceContext.nextTempStorageId();
        FilenameEncodingDetectResult result;
        try {
            List<StorageSourceConfig> configList = storageSourceConfigService.storageSourceAllParamToConfigList(
                    tempStorageId, type, storageSourceAllParam);
            result = StorageSourceContext.executeWithTempConfig(type, configList, tempStorageId,
                    service -> ((FilenameEncodingDetectable) service).detectFilenameEncoding());
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("文件名编码检测失败, type: {}, reason: {}", type, reason);
            result = FilenameEncodingDetectResult.fail("检测失败: " + reason);
        }
        result.setCostMs(System.currentTimeMillis() - start);
        return result;
    }

    /**
     * 列出指定路径下的文件夹, 供配置存储源时弹窗选择基础路径.
     *
     * @param   type
     *          存储源类型
     *
     * @param   storageSourceAllParam
     *          存储源所有参数(尚未保存)
     *
     * @param   path
     *          要浏览的路径；本地存储使用服务器绝对路径，其他类型从存储物理根开始，空值表示根入口
     *
     * @return  该路径下的文件夹列表(仅文件夹)
     */
    public List<StoragePathItemResult> browsePath(StorageTypeEnum type, StorageSourceAllParamDTO storageSourceAllParam, String path) {
        checkPrecondition(type, storageSourceAllParam);
        // 统一在进入临时建连前校验路径, 防止 .. 穿越(部分驱动的 fileList 不显式校验)
        FileUtils.checkPathSecurity(path);
        if (type == StorageTypeEnum.LOCAL) {
            return browseLocalPath(path);
        }
        resetBrowseRoot(storageSourceAllParam);

        int tempStorageId = StorageSourceContext.nextTempStorageId();
        List<StorageSourceConfig> configList =
                storageSourceConfigService.storageSourceAllParamToConfigList(tempStorageId, type, storageSourceAllParam);

        List<FileItemResult> fileList;
        try {
            fileList = StorageSourceContext.listFileWithTempConfig(type, configList, path, tempStorageId);
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("存储源临时路径浏览失败, type: {}, path: {}, reason: {}", type, path, reason);
            throw new BizException(ErrorCode.BIZ_STORAGE_INIT_ERROR, "浏览失败: " + reason);
        }

        return StoragePathItemResult.foldersOf(fileList);
    }

    /**
     * 本地配置选择器直接浏览服务器文件系统，避免存储内逻辑路径拼接丢失盘符。
     * Windows 的 "/" 是盘符列表入口；权限和文件操作仍使用已配置存储源的逻辑路径。
     */
    private List<StoragePathItemResult> browseLocalPath(String path) {
        String browsePath = StringUtils.isEmpty(path) ? StringUtils.SLASH : path;
        if (File.separatorChar == '\\' && StringUtils.SLASH.equals(browsePath)) {
            return Arrays.stream(File.listRoots())
                    .map(root -> localPathItem(root.toPath()))
                    .toList();
        }
        try {
            Path directory = Path.of(browsePath);
            if (!directory.isAbsolute()) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "本地目录浏览路径必须是绝对路径");
            }
            try (Stream<Path> children = Files.list(directory)) {
                return children.filter(Files::isDirectory).map(StorageConnectionTestService::localPathItem).toList();
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("本地目录浏览失败, path: {}, reason: {}", path, reason);
            throw new BizException(ErrorCode.BIZ_STORAGE_INIT_ERROR, "浏览失败: " + reason, e);
        }
    }

    private static StoragePathItemResult localPathItem(Path directory) {
        StoragePathItemResult item = new StoragePathItemResult();
        String fullPath = directory.toString().replace(File.separatorChar, '/');
        Path parent = directory.getParent();
        item.setName(parent == null ? fullPath : directory.getFileName().toString());
        item.setPath(parent == null ? StringUtils.SLASH : parent.toString().replace(File.separatorChar, '/'));
        item.setFullPath(fullPath);
        item.setType(FileTypeEnum.FOLDER);
        return item;
    }

    /**
     * 目录浏览的路径从存储的物理根开始，已包含基路径，因此转换参数前把表单中的基路径设为 "/"：
     * 驱动不会再次拼接基路径，基路径尚未填写的表单也能浏览。
     *
     * @param   storageSourceAllParam
     *          存储源所有参数(尚未保存)
     */
    private static void resetBrowseRoot(StorageSourceAllParamDTO storageSourceAllParam) {
        storageSourceAllParam.setFilePath(StringUtils.SLASH);
        storageSourceAllParam.setBasePath(StringUtils.SLASH);
    }

    /**
     * 浏览已保存存储源目录；尝试刷新并回填令牌后，使用表单参数建立临时连接。
     *
     * @param   storageId
     *          已保存存储源 ID, 用于触发 token 刷新并读取最新 token
     *
     * @param   type
     *          存储源类型
     *
     * @param   storageSourceAllParam
     *          存储源所有参数(表单当前值, 其 token 字段将被库中最新值覆盖)
     *
     * @param   path
     *          要浏览的路径；本地存储使用服务器绝对路径，其他类型从存储物理根开始，空值表示根入口
     *
     * @return  该路径下的文件夹列表(仅文件夹)
     */
    public List<StoragePathItemResult> browsePathForEdit(Integer storageId, StorageTypeEnum type,
                                                         StorageSourceAllParamDTO storageSourceAllParam, String path) {
        checkPrecondition(type, storageSourceAllParam);
        refreshAndOverrideToken(storageId, storageSourceAllParam);
        return browsePath(type, storageSourceAllParam, path);
    }

    /**
     * 使用已保存存储源刷新令牌并回填表单。非令牌刷新类型跳过；刷新失败记录警告，后续继续使用表单参数。
     * 调用前须先通过 {@link #checkPrecondition}：演示站和不支持连接探测的类型不会刷新令牌，避免请求服务商并写回存储源配置。
     *
     * @param   storageId
     *          已保存存储源 ID
     *
     * @param   allParam
     *          表单参数, 其 token 三字段将被库中最新值覆盖
     */
    private void refreshAndOverrideToken(Integer storageId, StorageSourceAllParamDTO allParam) {
        try {
            AbstractBaseFileService<?> service = StorageSourceContext.getByStorageId(storageId);
            if (!(service instanceof RefreshTokenService refreshTokenService)) {
                // 非 OAuth(无需刷新)存储源, token 不会过期, 用表单参数浏览即可
                return;
            }
            // 触发刷新(仅过期时真正刷新), 刷新成功会写回数据库并更新缓存
            refreshTokenService.ensureFreshTokenInfo(storageId, "存储源编辑浏览, storageId: " + storageId);
            // 读取刷新后的最新 token, 覆盖表单回填的过期快照
            allParam.applySavedTokens(storageSourceConfigService.selectStorageConfigByStorageId(storageId));
        } catch (Exception e) {
            // 存储源未初始化(未启用/初始化失败)等: 退化为用表单参数浏览, 不阻断
            log.warn("存储源编辑浏览刷新 token 失败, 退化为表单参数浏览, storageId: {}, reason: {}",
                    storageId, ExceptionMessageUtils.rootCauseSummary(e));
        }
    }

    /**
     * 校验临时连接参数、演示模式限制及存储源探测能力。
     *
     * @param   type
     *          存储源类型
     *
     * @param   storageSourceAllParam
     *          存储源所有参数
     */
    private void checkPrecondition(StorageTypeEnum type, StorageSourceAllParamDTO storageSourceAllParam) {
        // 演示站点禁止临时连接: Local 绝对路径浏览=服务器文件系统探测, 远程类型=SSRF/内网探测风险
        if (zFileProperties.isDemoSite()) {
            throw new BizException(ErrorCode.DEMO_SITE_DISABLE_OPERATOR);
        }
        if (type == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "存储源类型不能为空");
        }
        if (storageSourceAllParam == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "存储源参数不能为空");
        }
        if (StorageSourceContext.isConnectionProbeUnsupported(type)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, type.getDescription() + " 暂不支持连接测试, 请完成配置并保存后验证");
        }
    }

}