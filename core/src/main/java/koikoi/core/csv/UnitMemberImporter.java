package koikoi.core.csv;

import org.apache.commons.csv.CSVRecord;

import koikoi.core.auth.IdentityResolver;
import koikoi.core.unit.UnitType;

/** 批次匯入單位與主辦者（管理員用）。 */
public class UnitMemberImporter extends CsvImporter<UnitMemberImporter.Row> {
    private final IdentityResolver identities;

    public UnitMemberImporter(IdentityResolver identities) {
        this.identities = identities;
    }

    @Override
    protected String[] header() {
        return new String[] {"單位名稱", "單位類型", "主辦者信箱"};
    }

    @Override
    protected Row parse(CSVRecord row) {
        String name = value(row, "單位名稱");
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 50) {
            throw fail("單位名稱", "必填，50 字以內");
        }
        UnitType type = UnitType.parse(value(row, "單位類型"))
                .orElseThrow(() -> fail("單位類型", "須為行政單位、系所、學生自治組織或社團"));
        String email = identities.resolve(value(row, "主辦者信箱"))
                .orElseThrow(() -> fail("主辦者信箱", "不是學校信箱"))
                .email();
        return new Row(name, type, email);
    }

    /** 一列匯入資料。 */
    public record Row(String unitName, UnitType type, String email) {
    }
}
