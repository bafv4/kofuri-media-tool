package kofuri.core;

import java.nio.charset.Charset;

/**
 * 媒体の文字コード。全銀フォーマットは1バイト文字のみなので、1バイト=1文字で相互変換する。
 */
public enum Encoding {
    JIS("JIS(シフトJIS/半角カナ)"), EBCDIC("EBCDIC");

    public final String label;

    Encoding(String label) {
        this.label = label;
    }

    /**
     * 解釈できないバイトは私用領域の文字 U+E000＋バイト値 に対応させる。
     * 異なるバイトを同じ文字にしてしまうと、比較で「同じ」と誤判定するため。
     */
    private static final char UNKNOWN_BASE = '\uE000';

    public static boolean isUnknown(char ch) {
        return ch >= UNKNOWN_BASE && ch <= UNKNOWN_BASE + 0xFF;
    }

    public static boolean hasUnknown(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (isUnknown(s.charAt(i))) return true;
        }
        return false;
    }

    private static final char[] EBCDIC_TABLE = buildEbcdic();

    private static char[] buildEbcdic() {
        Charset cs = null;
        for (String name : new String[] {"IBM290", "x-IBM290", "Cp290", "IBM037"}) {
            try {
                if (Charset.isSupported(name)) {
                    cs = Charset.forName(name);
                    break;
                }
            } catch (RuntimeException ignore) {
                // 次の候補へ
            }
        }
        char[] t = new char[256];
        for (int i = 0; i < 256; i++) {
            char ch = '\uFFFD';
            if (cs != null) {
                String s = new String(new byte[] {(byte) i}, cs);
                if (s.length() == 1) ch = s.charAt(0);
            }
            t[i] = ch == '\uFFFD' ? (char) (UNKNOWN_BASE + i) : ch;
        }
        // 数字と空白はコードページによらず確定
        for (int d = 0; d < 10; d++) t[0xF0 + d] = (char) ('0' + d);
        t[0x40] = ' ';
        return t;
    }

    public String decode(byte[] b, int off, int len) {
        char[] out = new char[len];
        for (int i = 0; i < len; i++) {
            int v = b[off + i] & 0xFF;
            if (this == EBCDIC) {
                out[i] = EBCDIC_TABLE[v];
            } else if (v < 0x80) {
                out[i] = (char) v;
            } else if (v >= 0xA1 && v <= 0xDF) {
                out[i] = (char) (0xFF61 + (v - 0xA1)); // 半角カナ
            } else {
                out[i] = (char) (UNKNOWN_BASE + v);
            }
        }
        return new String(out);
    }

    /** 1文字を1バイトに変換する。変換できない文字は例外。 */
    public byte encode(char ch) {
        if (this == EBCDIC) {
            for (int i = 0; i < 256; i++) {
                if (EBCDIC_TABLE[i] == ch) return (byte) i;
            }
        } else {
            if (ch < 0x80) return (byte) ch;
            if (ch >= 0xFF61 && ch <= 0xFF9F) return (byte) (0xA1 + (ch - 0xFF61));
            if (isUnknown(ch)) return (byte) (ch - UNKNOWN_BASE);
        }
        throw new IllegalArgumentException("媒体の文字コードで表現できない文字です: '" + ch + "'");
    }

    public byte[] encode(String s) {
        byte[] b = new byte[s.length()];
        for (int i = 0; i < b.length; i++) b[i] = encode(s.charAt(i));
        return b;
    }
}
