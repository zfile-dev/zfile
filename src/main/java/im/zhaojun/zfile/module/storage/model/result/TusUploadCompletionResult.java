package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * tus 上传写入存储源的结果.
 *
 * @param   name
 *          写入存储源的最终文件名，按冲突策略重命名后可能与原文件名不同；跳过写入时为空
 * @param   skipped
 *          目标文件已存在且冲突策略为跳过时为 true
 */
@Schema(description = "tus 上传写入存储源的结果")
@RegisterReflectionForBinding
public record TusUploadCompletionResult(
        String name,
        boolean skipped
) {

}