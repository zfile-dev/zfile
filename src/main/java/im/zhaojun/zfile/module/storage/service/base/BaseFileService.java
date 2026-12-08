package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import org.springframework.lang.Nullable;

import java.util.List;

/**
 * ZFile 业务使用的文件服务。浏览、写入及上传准备使用访问者可见路径，下载地址使用存储源内路径。
 * 新驱动通过 {@link im.zhaojun.zfile.module.storage.driver.StorageBrowser} 接收已解析的浏览路径。
 *
 * @author zhaojun
 */
public interface BaseFileService {

    /**
     * 获取指定路径下的文件及文件夹
     *
     * @param   visibleFolderPath
     *          相对当前访问根目录的路径。普通浏览使用用户授权根，分享浏览使用分享根。
     *
     * @return  文件及文件夹列表，条目的 path 同样相对当前访问根目录。
     */
    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    List<FileItemResult> fileList(String visibleFolderPath) throws Exception;

    /**
     * 获取单个文件信息
     *
     * @param   pathAndName
     *          文件路径及文件名称
     *
     * @return  单个文件的内容.
     */
    @Nullable
    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    FileItemResult getFileItem(String pathAndName);

    /**
     * 创建新文件夹
     *
     * @param   path
     *          文件夹路径
     *
     * @param   name
     *          文件夹名称
     *
     * @return  是否创建成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.NEW_FOLDER)
    boolean newFolder(String path, String name);

    @FileOperatorCheck(FileOperatorTypeEnum.DELETE)
    boolean deleteFile(String path, String name);

    /**
     * 删除文件夹
     *
     * @param   path
     *          文件夹路径
     *
     * @param   name
     *          文件夹名称
     *
     * @return  是否删除成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.DELETE)
    boolean deleteFolder(String path, String name);

    /**
     * 复制文件。目标文件名 {@code targetName} 在绝大多数存储源（本地、S3、OneDrive、Google Drive、百度网盘、又拍云、WebDAV 等）
     * 均受支持；个别网盘（如 115 开放平台）原生接口不支持指定新名称，若传入不同名称会抛出不支持异常。
     *
     * @param   path
     *          文件路径
     *
     * @param   name
     *          文件名称
     *
     * @param   targetPath
     *          目标文件路径
     *
     * @param   targetName
     *          目标文件名称
     *
     * @return  是否复制成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.COPY)
    boolean copyFile(String path, String name, String targetPath, String targetName);

    /**
     * 复制文件夹。目标文件夹名 {@code targetName} 在支持文件夹复制的存储源中通常受支持；个别网盘（如 115 开放平台）
     * 原生接口不支持指定新名称，若传入不同名称会抛出不支持异常。
     *
     * @param   path
     *          文件夹路径
     *
     * @param   name
     *          文件夹名称
     *
     * @param   targetPath
     *          目标文件夹路径
     *
     * @param   targetName
     *          目标文件夹名称
     *
     * @return  是否复制成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.COPY)
    boolean copyFolder(String path, String name, String targetPath, String targetName);

    /**
     * 移动文件
     *
     * @param   path
     *          文件路径
     *
     * @param   name
     *          文件名称
     *
     * @param   targetPath
     *          目标文件路径
     *
     * @param   targetName
     *          目标文件名称
     *
     * @return  是否移动成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.MOVE)
    boolean moveFile(String path, String name, String targetPath, String targetName);

    /**
     * 移动文件夹
     *
     * @param   path
     *          文件夹路径
     *
     * @param   name
     *          文件夹名称
     *
     * @param   targetPath
     *          目标文件夹路径
     *
     * @param   targetName
     *          目标文件夹名称
     *
     * @return  是否移动成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.MOVE)
    boolean moveFolder(String path, String name, String targetPath, String targetName);

    /**
     * 重命名文件
     *
     * @param   path
     *          文件路径
     *
     * @param   name
     *          文件名称
     *
     * @param   newName
     *          新文件名称
     *
     * @return  是否重命名成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.RENAME)
    boolean renameFile(String path, String name, String newName);

    /**
     * 重命名文件夹
     *
     * @param   path
     *          文件夹路径
     *
     * @param   name
     *          文件夹名称
     *
     * @param   newName
     *          新文件夹名称
     *
     * @return  是否重命名成功
     */
    @FileOperatorCheck(FileOperatorTypeEnum.RENAME)
    boolean renameFolder(String path, String name, String newName);

    /**
     * 获取文件上传地址
     *
     * @param   path
     *          文件路径
     *
     * @param   name
     *          文件名称
     *
     * @param   size
     *          文件大小
     *
     * @return  文件上传地址
     */
    @FileOperatorCheck(FileOperatorTypeEnum.UPLOAD)
    String getUploadUrl(String path, String name, Long size);

    /**
     * 获取文件下载地址.
     *
     * @param   storageFilePath
     *          相对存储源配置根目录的文件路径，已包含访问根目录。
     *
     * @return  文件下载地址
     */
    String getDownloadUrl(String storageFilePath);

    StorageTypeEnum getStorageTypeEnum();

    void destroy();

}