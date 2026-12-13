package im.zhaojun.zfile.module.mcp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.mcp.model.entity.McpKey;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface McpKeyMapper extends BaseMapper<McpKey> {

    @Select("SELECT * FROM mcp_key WHERE user_id = #{userId}")
    McpKey findByUserId(int userId);

    @Delete("DELETE FROM mcp_key WHERE user_id = #{userId}")
    int deleteByUserId(int userId);

    @Update("UPDATE mcp_key SET last_used_time = #{usedAt} WHERE id = #{keyId} AND (last_used_time IS NULL OR last_used_time < #{usedAt})")
    int recordUsage(int keyId, Date usedAt);

}