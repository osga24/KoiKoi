package koikoi.core.csv;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import koikoi.core.exception.CsvImportException;
import koikoi.core.exception.DataAccessException;

/**
 * CSV 匯入（樣板方法）：編碼判斷、欄位檢查與逐列驗證的流程固定在這裡，子類別只定義欄位與單列解析。
 * 任何一列有錯就整份不匯入，並列出每個錯誤。
 */
public abstract class CsvImporter<T> {
    public static final int MAX_BYTES = 1024 * 1024;
    public static final int MAX_ROWS = 5000;
    /** 台灣的 Windows Excel 另存 CSV 時預設的編碼。 */
    private static final Charset BIG5 = Charset.forName("MS950");
    private static final CSVFormat FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader().setSkipHeaderRecord(true).setTrim(true).setAllowMissingColumnNames(true).get();

    /** 必要的欄位名稱；順序不拘。 */
    protected abstract String[] header();

    /** 解析一列；欄位有誤時丟出 {@link #fail} 的結果。 */
    protected abstract T parse(CSVRecord row);

    /** 讀取並驗證整份檔案；有任何錯誤時丟出 {@link CsvImportException}。 */
    public final List<T> read(InputStream in) {
        byte[] bytes;
        try {
            bytes = in.readNBytes(MAX_BYTES + 1);
        } catch (IOException e) {
            throw new DataAccessException("無法讀取上傳的檔案", e);
        }
        if (bytes.length > MAX_BYTES) {
            throw new CsvImportException(List.of("檔案超過 1 MB"));
        }
        List<T> items = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        try (BufferedReader reader = open(bytes); CSVParser parser = FORMAT.parse(reader)) {
            List<String> missing = Arrays.stream(header())
                    .filter(h -> !parser.getHeaderMap().containsKey(h)).toList();
            if (!missing.isEmpty()) {
                throw new CsvImportException(List.of("第 1 列缺少欄位：" + String.join("、", missing)));
            }
            int line = 1;
            for (CSVRecord row : parser) {
                line++;
                // Excel 常留下只有逗號的空白列
                if (row.stream().allMatch(String::isEmpty)) {
                    continue;
                }
                if (line - 1 > MAX_ROWS) {
                    throw new CsvImportException(List.of("超過 " + MAX_ROWS + " 列"));
                }
                try {
                    items.add(parse(row));
                } catch (FieldException e) {
                    errors.add("第 " + line + " 列「" + e.field + "」：" + e.getMessage());
                }
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            throw new CsvImportException(List.of("CSV 格式錯誤：" + e.getMessage()));
        }
        if (!errors.isEmpty()) {
            throw new CsvImportException(errors);
        }
        return items;
    }

    /** 取出欄位值（已去除前後空白）；缺值時為空字串。 */
    protected static String value(CSVRecord row, String column) {
        return row.isSet(column) ? row.get(column) : "";
    }

    /** 建立一個欄位錯誤，由 {@link #parse} 丟出。 */
    protected static RuntimeException fail(String column, String reason) {
        return new FieldException(column, reason);
    }

    /** 有 UTF-8 BOM 或能以 UTF-8 正確解碼就用 UTF-8，否則以 Big5（MS950）讀取。 */
    static BufferedReader open(byte[] bytes) {
        boolean bom = bytes.length >= 3 && (bytes[0] & 0xff) == 0xef && (bytes[1] & 0xff) == 0xbb
                && (bytes[2] & 0xff) == 0xbf;
        int offset = bom ? 3 : 0;
        Charset charset = bom || isUtf8(bytes) ? StandardCharsets.UTF_8 : BIG5;
        return new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(bytes, offset, bytes.length - offset), charset));
    }

    private static boolean isUtf8(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private static final class FieldException extends RuntimeException {
        private final String field;

        FieldException(String field, String reason) {
            super(reason);
            this.field = field;
        }
    }
}
