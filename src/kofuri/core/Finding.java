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
    public final String message;

    public Finding(Log.Level level, String target, String block, String recType, Integer oldNo, Integer newNo,
            String field, String oldValue, String newValue, String message) {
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

    /** ログ出力用の1行表現。 */
    public String toLogLine() {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(target).append(']');
        if (!block.isEmpty()) sb.append(" 委託者=").append(block);
        if (!recType.isEmpty()) sb.append(' ').append(recType);
        if (oldNo != null) sb.append(" 旧#").append(oldNo);
        if (newNo != null) sb.append(" 新#").append(newNo);
        if (!field.isEmpty()) {
            sb.append(' ').append(field).append(": 旧=[").append(oldValue).append("] 新=[").append(newValue).append(']');
        }
        sb.append(' ').append(message);
        return sb.toString();
    }
}
