package kofuri.core;

/** 媒体の1レコード（120バイト）。 */
public final class Rec {
    /** ファイル内のレコード番号（1始まり）。 */
    public final int no;
    /** 元ファイルのバイト列におけるレコード先頭位置。 */
    public final int offset;
    public final FieldDef.RecType type;
    /** 120文字に復号した内容。 */
    public final String text;

    Rec(int no, int offset, FieldDef.RecType type, String text) {
        this.no = no;
        this.offset = offset;
        this.type = type;
        this.text = text;
    }

    public String get(FieldDef f) {
        return text.substring(f.offset, f.offset + f.length);
    }

    /** 数字項目を数値として取得する。数字以外を含む場合は -1。 */
    public long num(FieldDef f) {
        return parseNum(get(f));
    }

    public static long parseNum(String s) {
        if (s.isEmpty()) return -1;
        long v = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch < '0' || ch > '9') return -1;
            v = v * 10 + (ch - '0');
        }
        return v;
    }
}
