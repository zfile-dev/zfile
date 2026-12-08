package im.zhaojun.zfile.module.log.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.log.model.dto.DownloadStorageOptionDTO;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 下载日志 Mapper 接口
 *
 * @author zhaojun
 */
@Mapper
public interface DownloadLogMapper extends BaseMapper<DownloadLog> {

    /**
     * 获取下载日志中出现过的存储源筛选选项（含已删除存储源）。
     *
     * @return  存储源选项列表（每个 storage_key 一项，名称取快照）
     */
    List<DownloadStorageOptionDTO> getStorageOptions();


    /**
     * 删除过期的短链下载日志
     *
     * @return  删除的行数
     */
    int deleteExpireShortLinkLog();

}