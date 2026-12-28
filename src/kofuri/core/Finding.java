package kofuri.core;

/** 照合・検証で検出した1件の事象（差異・警告など）。 */
public final class Finding {
    public final Log.Level level;
    /** 対象（"旧" / "新" / "旧⇔新"）。 */
    public final String target;
    /** 委託者コード等。ファイル全体に関する事象は空文字。 */
    public final String block;
    public final String recType;
    public final Integer oldNo;
    public final Integer newNo;
    public final String field;
    public final String oldValue;
    public final String newValue;
    /** 定型の説明。氏名・口座・金額・委託者コード・パスを含めない（ログに出力される）。 */
    public final String message;
    /** 明細を特定するための補足（氏名・口座・金額などを含み得る）。画面の結果一覧にだけ表示する。 */
    public final String detail;

    public Finding(Log.Level level, String target, String block, String recType, Integer oldNo, Integer newNo,
            String field, String oldValue, String newValue, String message) {
        this(level, target, block, recType, oldNo, newNo, field, oldValue, newValue, message, "");
    }

    private Finding(Log.Level level, String target, String block, String recType, Integer oldNo, Integer newNo,
            String field, String oldValue, String newValue, String message, String detail) {
        this.detail = detail;
        this.level = level;
        this.target = target;
        this.block = block == null ? "" : block;
        this.recType = recType == null ? "" : recType;
        this.oldNo = oldNo;
        this.newNo = newNo;
        this.field = field == null ? "" : field;
        this.oldValue = oldValue == null ? "" : oldValue;
        this.newValue = newValue == null ? "" : newValue;
        this.message = message;
    }

    public static Finding general(Log.Level level, String target, String block, String message) {
        return new Finding(level, target, block, null, null, null, null, null, null, message);
    }

    /** 補足（値を含む情報）を付けた複製を返す。 */
    public Finding withDetail(String d) {
        return new Finding(level, target, block, recType, oldNo, newNo, field, oldValue, newValue, message,
                d == null ? "" : d);
    }

    /** 画面の結果一覧に表示する内容（説明＋補足）。 */
    public String fullMessage() {
        return detail.isEmpty() ? message : message + " " + detail;
    }

    /**
     * ログ出力用の1行表現。レコード番号・項目名・定型の説明だけを出力し、
     * 委託者コード、旧値・新値、補足（氏名・口座・金額など）は出力しない。
     */
    public String toLogLine() {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(target).append(']');
        if (!recType.isEmpty()) sb.append(' ').append(recType);
        if (oldNo != null) sb.append(" 旧#").append(oldNo);
        if (newNo != null) sb.append(" 新#").append(newNo);
        if (!field.isEmpty()) sb.append(' ').append(field);
        sb.append(' ').append(message);
        return sb.toString();
    }
}
