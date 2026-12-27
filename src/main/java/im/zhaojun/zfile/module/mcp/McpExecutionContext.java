package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public class McpExecutionContext {

    private static final ThreadLocal<McpExecutionContext> CURRENT = new ThreadLocal<>();

    private final String toolName;

    private final McpPrincipal principal;

    private final String callId = UUID.randomUUID().toString();

    private final long started = System.nanoTime();

    @Setter
    private String target;

    @Setter
    private String arguments;

    @Setter
    private Set<Integer> storageIds;

    @Setter
    private boolean write;

    private String errorCode;

    private String errorMessage;

    public void failure(String code, String message) {
        errorCode = code;
        errorMessage = McpCallAudit.sanitizeText(message);
    }

    @Setter
    private BatchOutcome batch;

    public record BatchOutcome(long succeeded, long failed) {

    }

    public static Set<Integer> permittedStorageIds() {
        var context = current();
        return context == null ? null : context.storageIds;
    }

    public static boolean permitsStorage(Integer id) {
        var allowed = permittedStorageIds();
        return allowed == null || id != null && allowed.contains(id);
    }

    // 续传和轮询只携带任务 ID，须用任务绑定的存储源核对本次请求的权限。
    public static void requireStorage(Integer id) {
        if (!permitsStorage(id)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "目标存储源不在密钥授权范围");
        }
    }

    public String keyPrefix() {
        return principal.keyPrefix();
    }

    public static McpExecutionContext current() {
        return CURRENT.get();
    }

    public <T> T execute(Supplier<T> action) {
        McpExecutionContext previous = CURRENT.get();
        try {
            CURRENT.set(this);
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

}