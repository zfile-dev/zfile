package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyBatisPlusConfig;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.QueryUserRequest;
import im.zhaojun.zfile.module.user.model.response.UserDetailResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(classes = UserServiceListIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("UserService 用户列表查询集成测试")
class UserServiceListIntegrationTest {

    private static final List<Integer> USER_IDS = List.of(98101, 98102, 98103, 98104);

    @Autowired
    private UserService userService;

    @Autowired
    private UserMapper userMapper;

    @MockitoBean
    private UserSsoBindingMapper userSsoBindingMapper;

    @MockitoBean
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @MockitoBean
    private User2FAService user2FAService;

    @MockitoBean
    private ExternalAccountPolicy externalAccountPolicy;

    @MockitoBean
    private UserQueryService userQueryService;

    @MockitoBean
    private UserCommandService userCommandService;

    @MockitoBean
    private PasswordPolicyService passwordPolicyService;

    @MockitoBean
    private UserAccountIdentifierService userAccountIdentifierService;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private UserRootDirectoryService userRootDirectoryService;

    @MockitoBean
    private UserSessionService userSessionService;

    @MockitoBean
    private UserLicensePolicy userLicensePolicy;

    @BeforeEach
    void seed() {
        insert(98101, "zq-owner", "甲", "a@example.com", true);
        insert(98102, "member-b", "zq 昵称", "b@example.com", false);
        insert(98103, "member-c", "丙", "zq@example.com", true);
        insert(98104, "member-d", "丁", "d@example.com", false);
    }

    @AfterEach
    void cleanup() {
        userMapper.deleteByIds(USER_IDS);
    }

    static Stream<Arguments> keywordFilters() {
        return Stream.of(
                Arguments.of("关键词匹配用户名、昵称或邮箱并去除首尾空白",
                        (Consumer<QueryUserRequest>) r -> r.setKeyword(" zq "),
                        List.of(98101, 98102, 98103)),
                Arguments.of("关键词与其他条件取交集",
                        (Consumer<QueryUserRequest>) r -> {
                            r.setKeyword("zq");
                            r.setEnable(false);
                        },
                        List.of(98102)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("keywordFilters")
    @DisplayName("用户列表关键词过滤")
    void listUserDetail_keywordFilters(String name, Consumer<QueryUserRequest> customizer, List<Integer> expectedIds) {
        QueryUserRequest request = new QueryUserRequest();
        customizer.accept(request);

        List<Integer> ids = userService.listUserDetail(request).stream()
                .map(UserDetailResponse::getId)
                .filter(USER_IDS::contains)
                .toList();

        assertEquals(expectedIds, ids);
    }

    @Test
    @DisplayName("候选包括禁用用户且不装配权限与登录凭据")
    void listUserOptionsIncludesDisabledUsersWithoutEnrichment() {
        var options = userService.listUserOptions().stream().filter(user -> USER_IDS.contains(user.id())).toList();
        assertEquals(USER_IDS, options.stream().map(user -> user.id()).toList());
        assertEquals(List.of(98102, 98104), options.stream().filter(user -> !user.enable())
                .map(user -> user.id()).toList());
        verifyNoInteractions(user2FAService, userSsoBindingMapper, storageSourceCapabilityService, externalAccountPolicy);
    }

    private void insert(int id, String username, String nickname, String email, boolean enable) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setEmail(email);
        user.setEnable(enable);
        user.setPassword("hash");
        user.setSalt("salt");
        userMapper.insert(user);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = UserMapper.class)
    @Import({DataSourceBeanPostProcessor.class, MyDatabaseIdProvider.class, MyBatisPlusConfig.class,
            UserService.class})
    static class TestApplication {
    }

}