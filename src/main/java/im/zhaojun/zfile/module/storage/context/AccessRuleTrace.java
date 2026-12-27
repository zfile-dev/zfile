package im.zhaojun.zfile.module.storage.context;

import java.util.LinkedHashSet;
import java.util.Set;

/** 只在权限诊断调用栈内收集实际命中的规则标识，不记录路径、表达式或密码。 */
public final class AccessRuleTrace {

    private static final ScopedValue<Set<Match>> CURRENT = ScopedValue.newInstance();

    private AccessRuleTrace() {
    }

    public record Match(String type, Integer ruleId, String decision) {

    }

    public static Set<Match> collect(Runnable check) {
        var matches = new LinkedHashSet<Match>();
        ScopedValue.where(CURRENT, matches).run(check);
        return matches;
    }

    public static boolean active() {
        return CURRENT.isBound();
    }

    public static void hit(String type, Integer id, String decision) {
        if (CURRENT.isBound()) {
            CURRENT.get().add(new Match(type, id, decision));
        }
    }

}