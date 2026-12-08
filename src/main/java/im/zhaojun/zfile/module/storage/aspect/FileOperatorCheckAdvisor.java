package im.zhaojun.zfile.module.storage.aspect;

import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.Pointcut;
import org.springframework.aop.PointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Role;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * 在标注 {@link FileOperatorCheck} 的存储源服务方法上按其操作类型校验权限，所有经 Spring 代理调用存储源
 * 读写方法的入口都会经过这里。
 *
 * <p>入口仍要在前置步骤之前校验同一权限：{@code FileOperationOrchestrator} 在路径规则、上传规则、
 * 可执行内容和目录子项预检之前校验，否则无权限的请求会先触发这些检查及其存储读取，并收到规则错误而不是
 * 缺少操作权限；上传入口在冲突决策之前校验，跳过上传、冲突预检等不调用写方法的分支只能由入口拦截；
 * 批量删除、移动、复制逐项捕获异常，入口校验让无权限请求整体以 403 拒绝而不是逐项失败；
 * 新建文件需要的「新建文件」权限也没有对应的存储源方法。
 *
 * <p>以程序化 {@link PointcutAdvisor} 加纯 Java 注解匹配，取代 AspectJ {@code execution()} 切点：
 * {@code execution()} 切点经 AspectJ 全类型层级解析，名称混淆（{@code -H:AdvancedObfuscation}）改写第三方
 * 泛型父类型后该解析抛异常使整条切点被静默判失效，权限校验随之关闭；按注解存在性匹配不触发该解析，混淆下仍生效。
 * 注解标注在 {@code BaseFileService} 接口方法上，经 {@link AnnotatedElementUtils} 在实现类的重写方法上回溯识别。
 *
 * @author zhaojun
 */
@Component
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
public class FileOperatorCheckAdvisor implements PointcutAdvisor, MethodInterceptor {

    // 自动代理创建器在创建第一个业务 bean 之前（AOT 处理阶段同样）就会实例化所有 Advisor bean，直接注入的依赖会
    // 在那时连同其依赖链（直至 DataSource）一起创建：AOT 阶段没有数据库配置会失败，运行期这些 bean 也会因创建
    // 过早而漏掉部分代理。因此只持有 ObjectProvider，到方法调用时才取 bean。
    private final ObjectProvider<StoragePermissionService> storagePermissionService;

    public FileOperatorCheckAdvisor(ObjectProvider<StoragePermissionService> storagePermissionService) {
        this.storagePermissionService = storagePermissionService;
    }

    private final StaticMethodMatcherPointcut pointcut = new StaticMethodMatcherPointcut() {
        @Override
        public boolean matches(Method method, Class<?> targetClass) {
            // 注解标注在 BaseFileService 接口方法上，CGLIB 代理下需用 find 语义回溯接口/父类方法，
            // hasAnnotation 的 get 语义不回溯，匹配不到实现类的重写方法。
            return AnnotatedElementUtils.findMergedAnnotation(method, FileOperatorCheck.class) != null;
        }
    };

    @Override
    public Pointcut getPointcut() {
        return pointcut;
    }

    @Override
    public Advice getAdvice() {
        return this;
    }

    @Override
    public boolean isPerInstance() {
        return true;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        FileOperatorCheck annotation =
                AnnotatedElementUtils.findMergedAnnotation(invocation.getMethod(), FileOperatorCheck.class);
        AbstractBaseFileService<?> targetService = (AbstractBaseFileService<?>) invocation.getThis();
        storagePermissionService.getObject().check(targetService, annotation.value());
        return invocation.proceed();
    }

}