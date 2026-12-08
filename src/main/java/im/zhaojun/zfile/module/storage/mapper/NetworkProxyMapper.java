package im.zhaojun.zfile.module.storage.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import org.apache.ibatis.annotations.Mapper;

/**
 * 网络出站代理 Mapper。
 *
 * @author zhaojun
 */
@Mapper
public interface NetworkProxyMapper extends BaseMapper<NetworkProxy> {

}