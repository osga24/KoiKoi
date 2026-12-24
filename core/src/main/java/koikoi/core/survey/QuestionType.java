package koikoi.core.survey;

/** 題型：文字、單選、多選、1 到 5 分。 */
public enum QuestionType {
    TEXT,
    SINGLE,
    MULTI,
    RATING;

    /** 單選、多選要列出選項。 */
    public boolean hasOptions() {
        return this == SINGLE || this == MULTI;
    }
}
