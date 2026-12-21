package koikoi.server.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import koikoi.core.exception.ValidationException;
import koikoi.core.service.EventService;
import koikoi.core.service.SurveyService;
import koikoi.core.service.UnitService;
import koikoi.core.user.User;

/** CSV 匯入匯出（規格 9.2）。匯出先寫進記憶體，確認完整才回傳，不回傳不完整的檔案。 */
@RestController
@RequestMapping("/api")
public class CsvApi {
    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final EventService events;
    private final UnitService units;
    private final SurveyService surveys;

    public CsvApi(EventService events, UnitService units, SurveyService surveys) {
        this.events = events;
        this.units = units;
        this.surveys = surveys;
    }

    /** 報名名單（EVT-05）。 */
    @GetMapping("/manage/events/{eventId}/guests.csv")
    public ResponseEntity<byte[]> guests(User me, @PathVariable String eventId) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        events.exportGuests(me, eventId, out);
        return download("報名名單-" + eventId + ".csv", out);
    }

    /** 回饋問卷的回答，連同報名名單（FBK）。 */
    @GetMapping("/manage/events/{eventId}/feedback.csv")
    public ResponseEntity<byte[]> feedback(User me, @PathVariable String eventId) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        surveys.export(me, eventId, out);
        return download("回饋問卷-" + eventId + ".csv", out);
    }

    /** 我的參與紀錄（PRF-05）。 */
    @GetMapping("/me/participation.csv")
    public ResponseEntity<byte[]> participation(User me) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        events.exportParticipation(me, out);
        return download("參與紀錄.csv", out);
    }

    /** 批次匯入單位與主辦者（ADM-07）；檔案有錯時 422，{@code errors} 列出每一列的錯誤。 */
    @PostMapping("/admin/units/import")
    public Imported importMembers(User me, @RequestParam MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return new Imported(units.importMembers(me, in));
        } catch (IOException e) {
            throw new ValidationException("無法讀取上傳的檔案");
        }
    }

    public record Imported(int added) {
    }

    private static ResponseEntity<byte[]> download(String filename, ByteArrayOutputStream out) {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(out.toByteArray());
    }
}
