package im.zhaojun.zfile.module.storage;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

/**
 * 下载族「绝对入参契约」架构约束.
 *
 * <p>{@code getDownloadUrl} / {@code downloadToStream} 的入参是已相对 {@code param.basePath}
 * 的绝对路径（调用方：直链 {@code DirectLinkController}、短链 {@code ShortLinkController}、
 * 分享 {@code ShareLinkFileService} 均已拼好用户根目录 / sharePath）。这两个方法内部只能拼
 * {@code param.basePath}，<b>不得</b>直接调用 {@code getCurrentUserBasePath()} 或转调「相对入参」
 * 的 {@code getFileItem}，否则会对绝对路径二次拼接用户根目录，导致配置了非 {@code /}
 * 用户根目录的用户（含分享访问者）下载 404。</p>
 *
 * <p>仅检查方法体内的直接调用，协议测试另外覆盖委托调用中的实际后端路径。</p>
 */
@AnalyzeClasses(packages = "im.zhaojun.zfile.module.storage")
class DownloadPathContractTest {

    @ArchTest
    static final ArchRule 下载族不得二次拼接用户根目录 = methods()
            .that().haveName("getDownloadUrl").or().haveName("downloadToStream")
            .or().haveName("openRangeReader").or().haveName("consumeDownloadStream")
            .should(new ArchCondition<JavaMethod>("已解析的下载路径不再使用访问根转换") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    method.getMethodCallsFromSelf().forEach(call -> {
                        String target = call.getTarget().getName();
                        int paramCount = call.getTarget().getRawParameterTypes().size();
                        boolean violated = target.equals("getCurrentUserBasePath") || target.equals("toStoragePath")
                                || (target.equals("getFileItem") && paramCount == 1);
                        if (violated) {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 违反绝对入参契约：调用了 " + target));
                        }
                    });
                }
            });

}