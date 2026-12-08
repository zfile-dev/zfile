package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;

import java.util.List;
import java.util.Map;

/** 同一源目录中的同类型条目保留原名移动；返回失败条目的名称与原因，整批提交失败时抛出异常。 */
public interface BatchMoveSupport {

    Map<String, String> moveBatch(String source, List<String> names, String target, FileTypeEnum type);

}