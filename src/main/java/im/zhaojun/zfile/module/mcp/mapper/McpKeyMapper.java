package im.zhaojun.zfile.module.mcp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.mcp.model.entity.McpKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

@Mapper
public interface McpKeyMapper extends BaseMapper<McpKey> {

    @Select("SELECT * FROM mcp_key WHERE key_hash = #{digest} AND enabled = TRUE AND revoked = FALSE")
    McpKey findByDigest(String digest);

    // 发放密钥与修改全站策略在同一行串行，第一次申请也不能并发越过配额。SQLite 已持有写锁。
    @Select("SELECT name FROM system_config WHERE name = 'mcpEnabled'")
    @Select(value = "SELECT name FROM system_config WHERE name = 'mcpEnabled' FOR UPDATE", databaseId = "mysql")
    @Select(value = "SELECT name FROM system_config WHERE name = 'mcpEnabled' FOR UPDATE", databaseId = "postgresql")
    String lockPolicy();

    @Update("""
            UPDATE mcp_key SET last_used_time = #{usedAt}
            WHERE id = #{keyId} AND revision = #{revision} AND enabled = TRUE AND revoked = FALSE
            AND (last_used_time IS NULL OR last_used_time < #{usedAt})
            """)
    int recordUsage(int keyId, int revision, Date usedAt);

}