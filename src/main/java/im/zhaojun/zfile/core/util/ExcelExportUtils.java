package im.zhaojun.zfile.core.util;

import jakarta.servlet.http.HttpServletResponse;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 将列表数据按列定义写为 xlsx 响应。
 *
 * @author zhaojun
 */
public final class ExcelExportUtils {

    private ExcelExportUtils() {
    }

    /**
     * 写出单工作表 xlsx：首行为表头，之后每条记录一行。
     *
     * @param   response
     *          HTTP 响应
     * @param   sheetName
     *          工作表名称
     * @param   columns
     *          列定义，顺序即表格列顺序
     * @param   rows
     *          导出记录
     * @param   <T>
     *          记录类型
     * @throws  IOException
     *          写出响应失败
     */
    public static <T> void write(HttpServletResponse response, String sheetName,
                                 List<Column<T>> columns, List<T> rows) throws IOException {
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        try (Workbook workbook = new Workbook(response.getOutputStream(), "ZFile", "1.0")) {
            Worksheet worksheet = workbook.newWorksheet(sheetName);
            for (int col = 0; col < columns.size(); col++) {
                worksheet.width(col, columns.get(col).width());
                worksheet.value(0, col, columns.get(col).header());
            }
            for (int row = 0; row < rows.size(); row++) {
                T record = rows.get(row);
                for (int col = 0; col < columns.size(); col++) {
                    writeCell(worksheet, row + 1, col, columns.get(col).value().apply(record));
                }
            }
        }
    }

    /**
     * 数字写为数值单元格，其他值按字符串写入，null 留空。
     */
    private static void writeCell(Worksheet worksheet, int row, int col, Object value) {
        if (value instanceof Number number) {
            worksheet.value(row, col, number);
        } else {
            worksheet.value(row, col, Objects.toString(value, null));
        }
    }

    /**
     * 导出列定义。
     *
     * @param   header
     *          表头
     * @param   width
     *          列宽（字符数）
     * @param   value
     *          从记录中取单元格值
     * @param   <T>
     *          记录类型
     */
    public record Column<T>(String header, int width, Function<T, ?> value) {
    }

}