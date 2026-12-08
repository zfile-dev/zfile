package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * {@link UserLicensePolicy.Default} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserLicensePolicy 默认策略单元测试")
class UserLicensePolicyTest {

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private UserLicensePolicy.Default policy;

    @BeforeAll
    static void initTableInfo() {
        synchronized (TableInfoHelper.class) {
            if (TableInfoHelper.getTableInfo(User.class) == null) {
                TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), User.class);
            }
        }
    }

    @Test
    @DisplayName("默认策略最多支持 5 个业务用户，达到或超过上限时拒绝新增")
    void checkCanCreateUser_enforcesFiveUserLimit() {
        when(userMapper.selectCount(any())).thenReturn(4L, 5L, 7L);

        assertEquals(UserLicensePolicy.FREE_MAX_USERS, policy.getMaxUsers());
        assertDoesNotThrow(() -> policy.checkCanCreateUser());

        BizException atLimit = assertThrows(BizException.class, () -> policy.checkCanCreateUser());
        assertEquals(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED.getCode(), atLimit.getCode());

        BizException overLimit = assertThrows(BizException.class, () -> policy.checkCanCreateUser());
        assertEquals(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED.getCode(), overLimit.getCode());
    }

}