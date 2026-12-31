package kofuri.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import kofuri.core.FieldDef.RecType;

/**
 * 全銀フォーマット（口座振替）媒体ファイル。
 * <ul>
 * <li>120バイト固定長（改行なし）／CRLF・LF・CR 改行付きの両方に対応</li>
 * <li>末尾の EOF(0x1A)・改行は無視</li>
 * <li>JIS／EBCDIC は先頭バイトから自動判定</li>
 * <li>マルチ（ヘッダ～トレーラの繰り返し）に対応</li>
 * </ul>
 */
public final class MediaFile {

    public final String name;
    public final byte[] raw;
    public final Encoding encoding;
    public final boolean lineDelimited;
    public final List<Rec> records = new ArrayList<>();
    public final List<Block> blocks = new ArrayList<>();
    public boolean hasEndRecord;

    private MediaFile(String name, byte[] raw, Encoding encoding, boolean lineDelimited) {
        this.name = name;
        this.raw = raw;
        this.encoding = encoding;
        this.lineDelimited = lineDelimited;
    }

    public static MediaFile read(Path path) throws IOException, MediaFormatException {
        return parse(path.getFileName().toString(), Files.readAllBytes(path));
    }

    public static MediaFile parse(String name, byte[] raw) throws MediaFormatException {
        int end = raw.length;
        // 末尾の EOF(0x1A) と改行は内容に含めない（固定長ファイルの末尾にだけ改行が付く場合がある）
        while (end > 0 && (raw[end - 1] == 0x1A || raw[end - 1] == 0x0A || raw[end - 1] == 0x0D)) end--;
        if (end == 0) throw new MediaFormatException(name + ": ファイルが空です。");

        int first = raw[0] & 0xFF;
        Encoding enc;
        if (first == '1') {
            enc = Encoding.JIS;
        } else if (first == 0xF1) {
            enc = Encoding.EBCDIC;
        } else {
            throw new MediaFormatException(name + ": 先頭レコードがヘッダレコード(データ区分=1)ではありません。"
                    + "全銀フォーマットの媒体か確認してください。");
        }

        boolean lined = false;
        for (int i = 0; i < end; i++) {
            if (raw[i] == 0x0A || raw[i] == 0x0D) {
                lined = true;
                break;
            }
        }

        MediaFile mf = new MediaFile(name, raw, enc, lined);
        List<int[]> spans = new ArrayList<>(); // {offset}
        if (lined) {
            int pos = 0;
            int line = 0;
            while (pos < end) {
                int e = pos;
                while (e < end && raw[e] != 0x0A && raw[e] != 0x0D) e++;
                line++;
                int len = e - pos;
                if (len == Layout.RECORD_LENGTH) {
                    spans.add(new int[] {pos});
                } else if (len != 0) {
                    throw new MediaFormatException(name + ": " + line + "行目の長さが " + len
                            + " バイトです（1レコードは120バイトである必要があります）。");
                }
                // 改行を1つ読み飛ばす
                if (e < end) {
                    if (raw[e] == 0x0D && e + 1 < end && raw[e + 1] == 0x0A) e += 2;
                    else e += 1;
                }
                pos = e;
            }
        } else {
            if (end % Layout.RECORD_LENGTH != 0) {
                throw new MediaFormatException(name + ": ファイルサイズ(" + end
                        + "バイト)が120バイトの倍数ではありません。");
            }
            for (int pos = 0; pos < end; pos += Layout.RECORD_LENGTH) spans.add(new int[] {pos});
        }

        Block cur = null;
        int no = 0;
        for (int[] sp : spans) {
            no++;
            String text = enc.decode(raw, sp[0], Layout.RECORD_LENGTH);
            RecType type = RecType.of(text.charAt(0));
            if (type == null) {
                throw new MediaFormatException(name + ": レコード#" + no + " のデータ区分 '" + text.charAt(0)
                        + "' は不正です（1,2,8,9 のいずれか）。");
            }
            Rec rec = new Rec(no, sp[0], type, text);
            mf.records.add(rec);
            if (mf.hasEndRecord && type != RecType.HEADER && cur == null) {
                throw new MediaFormatException(name + ": レコード#" + no + " エンドレコードの後に"
                        + type.label + "レコードがあります。");
            }
            switch (type) {
                case HEADER:
                    if (cur != null) {
                        throw new MediaFormatException(name + ": レコード#" + no
                                + " トレーラレコードがないまま次のヘッダレコードが現れました。");
                    }
                    cur = new Block(mf.blocks.size() + 1, rec);
                    mf.blocks.add(cur);
                    break;
                case DATA:
                    if (cur == null) {
                        throw new MediaFormatException(name + ": レコード#" + no
                                + " ヘッダレコードより前にデータレコードがあります。");
                    }
                    cur.data.add(rec);
                    break;
                case TRAILER:
                    if (cur == null) {
                        throw new MediaFormatException(name + ": レコード#" + no
                                + " 対応するヘッダレコードのないトレーラレコードです。");
                    }
                    cur.trailer = rec;
                    cur = null;
                    break;
                case END:
                    if (cur != null) {
                        throw new MediaFormatException(name + ": レコード#" + no
                                + " トレーラレコードがないままエンドレコードが現れました。");
                    }
                    mf.hasEndRecord = true;
                    break;
                default:
                    throw new AssertionError();
            }
        }
        if (cur != null) {
            throw new MediaFormatException(name + ": 最後の委託者(" + cur.consignorCode()
                    + ")のトレーラレコードがありません。");
        }
        return mf;
    }

    public boolean isMulti() {
        return blocks.size() > 1;
    }

    public String describe() {
        int data = 0;
        for (Block b : blocks) data += b.data.size();
        return name + ": " + encoding.label + " / " + (lineDelimited ? "改行あり" : "改行なし(固定長)") + " / "
                + (isMulti() ? "マルチ(委託者 " + blocks.size() + " 件)" : "シングル") + " / 全 " + records.size()
                + " レコード(データ " + data + " 件)";
    }

    /**
     * 媒体単体の整合性を検査する（数字項目の妥当性、トレーラ合計とデータ明細の一致など）。
     *
     * @param target 表示用の対象名（"旧" / "新"）
     */
    public FindingList validate(String target) {
        FindingList out = new FindingList();
        boolean isOld = target.startsWith("旧");
        if (!hasEndRecord) {
            out.add(Finding.general(Log.Level.WARN, target, "", "エンドレコード(データ区分=9)がありません。"));
        }
        // 金額・合計欄以外の数字項目の不正は、同じ委託者・同じ項目ごとに1件にまとめて警告する
        // （全明細で同じ欄が空白、といった場合に警告が明細件数ぶん並ぶのを避ける）
        java.util.Map<String, Object[]> grouped = new java.util.LinkedHashMap<>(); // {先頭レコード, 項目, 値, 件数}
        for (Rec r : records) {
            if (Encoding.hasUnknown(r.text)) {
                out.add(new Finding(Log.Level.WARN, target, blockOf(r), r.type.label, isOld ? r.no : null,
                        isOld ? null : r.no, null, null, null,
                        "この媒体の文字コード(" + encoding.label + ")で解釈できないバイトが含まれています（バイト値で比較します）。"));
            }
            for (FieldDef f : Layout.fieldsOf(r.type)) {
                if (!f.numeric) continue;
                String v = r.get(f);
                if (Rec.parseNum(v) < 0) {
                    boolean critical = f == Layout.D_KINGAKU || f == Layout.T_TOTAL_COUNT
                            || f == Layout.T_TOTAL_AMOUNT;
                    if (critical) {
                        out.add(new Finding(Log.Level.ERROR, target, blockOf(r), r.type.label,
                                isOld ? r.no : null, isOld ? null : r.no, f.name, isOld ? v : "", isOld ? "" : v,
                                "数字項目に数字以外が含まれています。"));
                    } else {
                        Object[] g = grouped.computeIfAbsent(blockOf(r) + '\u0001' + f,
                                k -> new Object[] {r, f, v, 0});
                        g[3] = (Integer) g[3] + 1;
                    }
                }
            }
        }
        for (Object[] g : grouped.values()) {
            Rec r = (Rec) g[0];
            FieldDef f = (FieldDef) g[1];
            String v = (String) g[2];
            int n = (Integer) g[3];
            out.add(new Finding(Log.Level.WARN, target, blockOf(r), r.type.label, isOld ? r.no : null,
                    isOld ? null : r.no, f.name, isOld ? v : "", isOld ? "" : v,
                    "数字項目に数字以外が含まれています" + (n > 1 ? "（同じ項目で計 " + n + " レコード。先頭のみ表示）。" : "。")));
        }
        for (Block b : blocks) {
            String shubetsu = b.header.get(Layout.H_SHUBETSU);
            // 種別コードは 91(口座振替) が標準だが、ゆうちょ銀行では 30 など別の値の媒体もある。
            // 91 以外でも処理は続け、参考情報として知らせる（新旧で値が違えばヘッダの差異として検出される）。
            if (!"91".equals(shubetsu)) {
                out.add(Finding.general(Log.Level.INFO, target, b.consignorCode(),
                        "種別コードが 91 以外です: [" + shubetsu + "]"));
            }
            long sum = 0;
            boolean bad = false;
            for (Rec d : b.data) {
                long a = d.num(Layout.D_KINGAKU);
                if (a < 0) bad = true;
                else sum += a;
            }
            long tc = b.trailer.num(Layout.T_TOTAL_COUNT);
            long ta = b.trailer.num(Layout.T_TOTAL_AMOUNT);
            if (tc >= 0 && tc != b.data.size()) {
                out.add(Finding.general(Log.Level.ERROR, target, b.consignorCode(), "トレーラの合計件数(" + tc
                        + ")がデータレコード件数(" + b.data.size() + ")と一致しません。"));
            }
            if (!bad && ta >= 0 && ta != sum) {
                out.add(Finding.general(Log.Level.ERROR, target, b.consignorCode(),
                        "トレーラの合計金額がデータレコードの引落金額合計と一致しません。")
                        .withDetail("（トレーラ=" + ta + " 明細合計=" + sum + "）"));
            }
        }
        return out;
    }

    private String blockOf(Rec r) {
        String code = "";
        for (Block b : blocks) {
            if (b.header.no <= r.no) code = b.consignorCode();
            else break;
        }
        return r.type == RecType.END ? "" : code;
    }
}
