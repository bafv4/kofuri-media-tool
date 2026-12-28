package kofuri.core;

/** 全銀フォーマット（口座振替）の1項目の定義。 */
public final class FieldDef {

    public enum RecType {
        HEADER('1', "ヘッダ"), DATA('2', "データ"), TRAILER('8', "トレーラ"), END('9', "エンド");

        public final char code;
        public final String label;

        RecType(char code, String label) {
            this.code = code;
            this.label = label;
        }

        public static RecType of(char c) {
            for (RecType t : values()) {
                if (t.code == c) return t;
            }
            return null;
        }
    }

    public final RecType rec;
    public final String name;
    /** レコード先頭からの位置（0始まり）。 */
    public final int offset;
    public final int length;
    /** true: 数字項目(N) / false: 文字項目(C) */
    public final boolean numeric;

    FieldDef(RecType rec, String name, int offset, int length, boolean numeric) {
        this.rec = rec;
        this.name = name;
        this.offset = offset;
        this.length = length;
        this.numeric = numeric;
    }

    @Override
    public String toString() {
        return rec.label + "." + name;
    }
}
