package koikoi.core.csv;

import java.util.Arrays;
import java.util.List;

import koikoi.core.event.Registration;
import koikoi.core.user.Student;

/** 匯出活動報名名單（主辦者用）。 */
public class ParticipantExporter extends CsvExporter<Registration> {
    @Override
    protected String[] header() {
        return new String[] {"學號", "姓名", "Email", "報名時間", "報到時間", "報到方式"};
    }

    @Override
    protected List<String> toRow(Registration r) {
        Student s = r.getStudent();
        return Arrays.asList(s.getStudentId(), s.getName(), s.getEmail(), format(r.getRegisteredAt()),
                format(r.getCheckedInAt()), r.getCheckInType() == null ? null : r.getCheckInType().getLabel());
    }
}
