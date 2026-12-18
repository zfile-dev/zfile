package im.zhaojun.zfile.module.user.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record BatchUserPermissionRequest(@NotEmpty List<@Positive @NotNull Integer> userIds,
                                         @NotEmpty List<@Positive @NotNull Integer> storageIds,
                                         @NotNull Operation operation, @NotNull List<@NotBlank String> permissions,
                                         @NotNull Boolean enableAccess) {

    public enum Operation {

        ADD,

        REMOVE,

        REPLACE

    }

}