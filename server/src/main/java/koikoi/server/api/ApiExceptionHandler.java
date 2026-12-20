package koikoi.server.api;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import koikoi.core.exception.AlreadyCheckedInException;
import koikoi.core.exception.CsvImportException;
import koikoi.core.exception.DataAccessException;
import koikoi.core.exception.DeliveryException;
import koikoi.core.exception.KoiKoiException;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.PermissionDeniedException;

/**
 * 把業務例外轉成 RFC 9457 Problem Details：{@code detail} 為可直接顯示的中文，
 * {@code code} 為例外名稱，給掃描頁決定畫面。
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(KoiKoiException.class)
    public ProblemDetail handle(KoiKoiException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(statusOf(e), e.getMessage());
        problem.setProperty("code", e.getClass().getSimpleName());
        switch (e) {
            case AlreadyCheckedInException already ->
                problem.setProperty("result", CheckInApi.CheckInResult.of(already.getRegistration()));
            case CsvImportException failed -> problem.setProperty("errors", failed.getErrors());
            default -> {
            }
        }
        return problem;
    }

    /** 兩個請求同時寫入同一筆資料，撞到資料庫的唯一約束。 */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handle(DataIntegrityViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "資料剛被其他操作更新，請重新整理後再試一次");
    }

    /** JSON 格式或欄位型別不對（例如日期格式錯誤），當成欄位驗證失敗。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handle(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, "資料格式不正確，請檢查後再送出");
    }

    /** 查詢參數型別不對（例如不存在的活動分類）。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handle(MethodArgumentTypeMismatchException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "參數格式不正確");
    }

    private static HttpStatus statusOf(KoiKoiException e) {
        return switch (e) {
            case PermissionDeniedException _ -> HttpStatus.FORBIDDEN;
            case NotFoundException _ -> HttpStatus.NOT_FOUND;
            case AlreadyCheckedInException _ -> HttpStatus.CONFLICT;
            case DeliveryException _ -> HttpStatus.SERVICE_UNAVAILABLE;
            case DataAccessException _ -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    }
}
