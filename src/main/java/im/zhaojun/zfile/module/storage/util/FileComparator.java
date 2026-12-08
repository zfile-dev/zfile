package im.zhaojun.zfile.module.storage.util;

import cn.hutool.core.comparator.CompareUtil;
import im.zhaojun.zfile.core.util.NaturalOrderComparator;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;

import java.util.Comparator;

/**
 * 文件比较器，按指定字段和方向排序，可选文件夹优先；名称按自然顺序比较且不区分大小写。
 *
 * @author zhaojun
 */
public class FileComparator implements Comparator<FileItemResult> {

    private final String sortBy;

    private final String order;

    private final boolean folderFirst;

    public FileComparator(String sortBy, String order, boolean folderFirst) {
        this.sortBy = sortBy;
        this.order = order;
        this.folderFirst = folderFirst;
    }


    /**
     * 按 sortBy 与 order 比较两个文件, folderFirst 为 true 时文件夹排在文件之前.
     *
     * @param   o1
     *          第一个文件
     *
     * @param   o2
     *          第二个文件
     *
     * @return  比较结果
     */
    @Override
    public int compare(FileItemResult o1, FileItemResult o2) {
        FileTypeEnum o1Type = o1.getType();
        FileTypeEnum o2Type = o2.getType();

        if (folderFirst && !o1Type.equals(o2Type)) {
            if (o1Type.equals(FileTypeEnum.FOLDER)) {
                return -1;
            } else {
                return 1;
            }
        }

        return compareBySortField(o1, o2, o1Type, o2Type);
    }

    private int compareBySortField(FileItemResult o1,
                                   FileItemResult o2,
                                   FileTypeEnum o1Type,
                                   FileTypeEnum o2Type) {
        NaturalOrderComparator naturalOrderComparator = new NaturalOrderComparator();
        int result = switch (sortBy) {
            case "time" -> CompareUtil.compare(o1.getTime(), o2.getTime());
            case "size" -> CompareUtil.compare(o1.getSize(), o2.getSize());
            default -> naturalOrderComparator.compare(o1.getName(), o2.getName());
        };

        // 不按目录优先时，同排序值的文件和目录再按名称排序，保证结果稳定。
        if (result == 0 && !o1Type.equals(o2Type) && !"name".equals(sortBy)) {
            result = naturalOrderComparator.compare(o1.getName(), o2.getName());
        }

        return "asc".equals(order) ? result : -result;
    }

}