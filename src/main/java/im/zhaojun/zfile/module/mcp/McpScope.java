package im.zhaojun.zfile.module.mcp;

import java.util.Arrays;

public enum McpScope {

    FILE_READ("file:read"),
    FILE_WRITE("file:write"),
    ADMIN_READ("admin:read"),
    ADMIN_WRITE("admin:write");

    private final String value;

    McpScope(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public boolean isWrite() {
        return this == FILE_WRITE || this == ADMIN_WRITE;
    }

    public static boolean isValid(String value) {
        return Arrays.stream(values()).anyMatch(scope -> scope.value.equals(value));
    }

}