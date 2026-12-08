package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.user.service.UserLicensePolicy;
import im.zhaojun.zfile.module.user.service.UserRootDirectoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserSsoBindingService 单元测试")
class UserSsoBindingServiceTest {

    @Mock
    private UserSsoBindingTransactionService transactionService;

    @Mock
    private UserRootDirectoryService userRootDirectoryService;

    @Mock
    private UserLicensePolicy userLicensePolicy;

    @InjectMocks
    private UserSsoBindingService userSsoBindingService;

    @Test
    @DisplayName("JIT 建号事务提交后创建用户目录")
    void jitCreate_shouldInitializeRootDirectoriesAfterTransaction() {
        ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2,
                null, "subject-1", "octocat", null, "Octocat", null);
        when(transactionService.jitCreate(identity))
                .thenReturn(new UserSsoBindingTransactionService.JitCreateResult(31, new UserSsoBinding()));

        userSsoBindingService.jitCreate(identity);

        InOrder inOrder = inOrder(userLicensePolicy, transactionService, userRootDirectoryService);
        inOrder.verify(userLicensePolicy).checkCanCreateUser();
        inOrder.verify(transactionService).jitCreate(identity);
        inOrder.verify(userRootDirectoryService).initializeTemplateRootDirectories(31);
    }

}