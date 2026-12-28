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
        // 明細やパスを含む自由文、旧値・新値、委託者コードは画面の結果一覧だけで扱う。
        if (!recType.isEmpty()) sb.append(' ').append(recType);
        if (oldNo != null) sb.append(" 旧#").append(oldNo);
        if (newNo != null) sb.append(" 新#").append(newNo);
        if (!field.isEmpty()) sb.append(' ').append(field);
        if (target.equals("旧→新")) {
            // 反映処理の診断は固定文のみ。
            sb.append(' ').append(message);
        } else if (message.startsWith("旧媒体にのみ")) {
            sb.append(" 旧のみ");
        } else if (message.startsWith("新媒体にのみ")) {
            sb.append(" 新のみ");
        } else {
            sb.append(" 照合・形式検査の検出事項");
        }
        return sb.toString();
    }
}
