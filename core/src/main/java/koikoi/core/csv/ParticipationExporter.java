package koikoi.core.csv;

import java.util.Arrays;
import java.util.List;

import koikoi.core.event.Event;
import koikoi.core.event.Registration;

/** 匯出我的參與紀錄（學生用）。 */
public class ParticipationExporter extends CsvExporter<Registration> {
    @Override
    protected String[] header() {
        return new String[] {"學期", "活動", "單位", "日期", "認證時數"};
    }

    @Override
    protected List<String> toRow(Registration r) {
        Event e = r.getEvent();
        return Arrays.asList(r.semester().toString(), e.getTitle(), e.getUnit().getName(),
                e.getStartTime().toLocalDate().toString(),
                e.getCreditHours() == null ? null : e.getCreditHours().toPlainString());
    }
}
