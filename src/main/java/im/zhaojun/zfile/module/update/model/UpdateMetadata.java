package im.zhaojun.zfile.module.update.model;

import lombok.Data;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档站维护的更新元数据.
 *
 * @author zhaojun
 */
@Data
@RegisterReflectionForBinding
public class UpdateMetadata {

    private Integer schemaVersion;

    private String latestVersion;

    private String releaseDate;

    private String title;

    private String summary;

    private String changelogUrl;

    private String downloadUrl;

    private List<UpdateSection> sections = new ArrayList<>();

}