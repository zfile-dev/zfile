package im.zhaojun.zfile.module.mcp;

import java.util.function.Supplier;

public record McpExecutionContext(String toolName, String keyPrefix) {

    private static final ThreadLocal<McpExecutionContext> CURRENT = new ThreadLocal<>();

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