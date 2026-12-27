package im.zhaojun.zfile.module.mcp.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;

@Getter
@Setter
@TableName("mcp_key")
public class McpKey {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private Integer userId;

    private String name;

    private String keyPrefix;

    private String keyHint;

    @JsonIgnore
    private String keyHash;

    private Date createTime;

    private Date lastUsedTime;

    @JsonIgnore
    private String grantJson;

    private long expiresAt;

    private boolean enabled;

    private boolean revoked;

    private int revision;

    public String masked() {
        return keyPrefix + "****" + keyHint;
    }

}