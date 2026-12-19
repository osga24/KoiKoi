package koikoi.core.exception;

import java.util.List;

/** CSV 匯入失敗；附上每一列的錯誤（第幾列、哪個欄位、原因）。 */
public class CsvImportException extends KoiKoiException {
    private final List<String> errors;

    public CsvImportException(List<String> errors) {
        super("匯入失敗，共 " + errors.size() + " 個錯誤，整份檔案都沒有匯入");
        this.errors = List.copyOf(errors);
    }

    public List<String> getErrors() {
        return errors;
    }
}
