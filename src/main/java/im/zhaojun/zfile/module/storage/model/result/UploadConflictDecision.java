package im.zhaojun.zfile.module.storage.model.result;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 上传写入前的冲突决策结果, 以写入那一刻的真实存储状态为准.
 *
 * @author zhaojun
 */
@Data
@AllArgsConstructor(staticName = "of")
public class UploadConflictDecision {

    private String path;

    private String originalName;

    private String name;

    private boolean skipped;

    private boolean renamed;

    @JsonIgnore
    private boolean overwriting;

    /**
     * 构造一个需要写入的决策, 根据最终名是否变化判定是否重命名.
     *
     * @param   path
     *          上传目录
     * @param   originalName
     *          原始文件名
     * @param   name
     *          最终写入文件名
     * @return  写入决策
     */
    public static UploadConflictDecision upload(String path, String originalName, String name) {
        return of(path, originalName, name, false, !originalName.equals(name), false);
    }

    /**
     * 构造一个跳过的决策.
     *
     * @param   path
     *          上传目录
     * @param   name
     *          文件名
     * @return  跳过决策
     */
    public static UploadConflictDecision skipped(String path, String name) {
        return of(path, name, name, true, false, false);
    }

}