package koikoi.core.csv;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

import koikoi.core.exception.DataAccessException;

/**
 * CSV 匯出（樣板方法）：BOM、公式注入防護、跳脫與錯誤檢查的流程固定在這裡，子類別只定義欄位。
 */
public abstract class CsvExporter<T> {
    protected static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    protected abstract String[] header();

    /** 一筆資料轉成一列；null 寫成空字串。 */
    protected abstract List<String> toRow(T item);

    /**
     * 寫出整份 CSV。開頭加 UTF-8 BOM 讓 Excel 正確顯示中文；寫完檢查
     * {@link PrintWriter#checkError()}，失敗時丟出例外。不會關閉 {@code out}。
     */
    public final void write(List<T> items, OutputStream out) {
        PrintWriter writer = new PrintWriter(new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8)));
        writer.write('\uFEFF');
        try {
            CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setHeader(header()).get());
            for (T item : items) {
                printer.printRecord(toRow(item).stream().map(CsvExporter::escapeFormula).toList());
            }
            printer.flush();
        } catch (IOException e) {
            throw new DataAccessException("匯出失敗", e);
        }
        if (writer.checkError()) {
            throw new DataAccessException("匯出失敗");
        }
    }

    /** 以 {@code =}、{@code +}、{@code -}、{@code @}、tab、CR 開頭的欄位前加 {@code '}，防止試算表公式注入。 */
    static String escapeFormula(String value) {
        if (value == null) {
            return "";
        }
        return !value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }

    protected static String format(LocalDateTime time) {
        return time == null ? null : TIME.format(time);
    }
}
