package im.zhaojun.zfile.module.user.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record BatchLoginPolicyRequest(@NotEmpty List<@NotNull @Positive Integer> userIds, @NotBlank String loginPolicy) {

}