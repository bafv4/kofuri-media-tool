package kofuri.core;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import kofuri.core.CompareResult.BlockPair;
import kofuri.core.Log.Level;

/**
 * 旧媒体（金融機関からの返却媒体）の振替結果を、新システムで再発行した同一対象の媒体へ反映する。
 * <p>
 * 出力は「新媒体のバイト列」のうち、振替結果コード（およびトレーラの振替済／不能欄）だけを書き換えたもの。
 * 自由使用欄を含むその他のバイトは新媒体のまま変更しない。
 */
public final class ResultReflector {

    /** トレーラの振替済／振替不能 件数・金額の扱い。 */
    public enum TrailerMode {
        RECALC("反映後の明細から再集計して更新"), COPY("旧媒体(返却)の値を転記"), NONE("更新しない");

        public final String label;

        TrailerMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public static final class Result {
        /** 反映前の新旧照合結果（振替結果関連項目を除いて比較）。 */
        public CompareResult compare;
        public final List<Finding> findings = new ArrayList<>();
        /** 反映後の媒体。エラーで中止した場合は null。 */
        public byte[] output;
        public int reflected;
        /** 結果コード別 {件数, 金額}。 */
        public final Map<Character, long[]> stats = new TreeMap<>();

        public int count(Level lv) {
            int c = 0;
            for (Finding f : findings) {
                if (f.level == lv) c++;
            }
            return c;
        }

        public boolean success() {
            return output != null;
        }
    }

    private static final String BOTH = "旧→新";

    private ResultReflector() {
    }

    public static Result reflect(MediaFile oldM, MediaFile newM, CompareOptions baseOpt, TrailerMode mode,
            Log log) {
        Result r = new Result();
        CompareOptions opt = baseOpt.withoutResultFields();

        log.info("反映前照合: 振替結果コードとトレーラの振替済／不能欄を除いて新旧の同値確認を行います。");
        r.compare = MediaComparator.compare(oldM, newM, opt);
        r.findings.addAll(r.compare.findings);
        if (!r.compare.isEquivalent()) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "",
                    "新旧媒体が同値でないため、振替結果の反映を中止しました（出力ファイルは作成しません）。"));
            return r;
        }

        byte[] out = newM.raw.clone();
        BitSet allowed = new BitSet(out.length);
        Encoding enc = newM.encoding;

        for (BlockPair bp : r.compare.blockPairs) {
            String code = bp.oldBlock.consignorCode();
            long okC = 0, okA = 0, ngC = 0, ngA = 0;

            for (Rec[] p : bp.pairs) {
                Rec o = p[0];
                Rec n = p[1];
                char rc = o.get(Layout.D_RESULT).charAt(0);
                char cur = n.get(Layout.D_RESULT).charAt(0);
                if (rc < '0' || rc > '9') {
                    r.findings.add(new Finding(Level.ERROR, BOTH, code, o.type.label, o.no, n.no,
                            Layout.D_RESULT.name, String.valueOf(rc), String.valueOf(cur),
                            "旧媒体の振替結果コードが数字ではありません: " + MediaComparator.summary(o)));
                    continue;
                }
                if ("0123489".indexOf(rc) < 0) {
                    r.findings.add(new Finding(Level.WARN, BOTH, code, o.type.label, o.no, n.no,
                            Layout.D_RESULT.name, String.valueOf(rc), String.valueOf(cur),
                            "全銀規定外の振替結果コードです（そのまま反映します）: " + MediaComparator.summary(o)));
                }
                if (cur != '0' && cur != ' ') {
                    r.findings.add(new Finding(Level.WARN, BOTH, code, o.type.label, o.no, n.no,
                            Layout.D_RESULT.name, String.valueOf(rc), String.valueOf(cur),
                            "新媒体に既に振替結果コードが設定されています（上書きします）: "
                                    + MediaComparator.summary(o)));
                }
                int pos = n.offset + Layout.D_RESULT.offset;
                out[pos] = enc.encode(rc);
                allowed.set(pos);
                r.reflected++;

                long amt = o.num(Layout.D_KINGAKU);
                long[] st = r.stats.computeIfAbsent(rc, k -> new long[2]);
                st[0]++;
                st[1] += amt;
                if (rc == '0') {
                    okC++;
                    okA += amt;
                } else {
                    ngC++;
                    ngA += amt;
                }
            }

            // 照合キー重複で、どちらに付けるべきか判別できないもの
            for (List<Rec[]> g : bp.duplicateGroups) {
                boolean differ = false;
                for (Rec[] p : g) {
                    if (!p[0].get(Layout.D_RESULT).equals(g.get(0)[0].get(Layout.D_RESULT))) differ = true;
                }
                if (differ) {
                    StringBuilder nos = new StringBuilder();
                    for (Rec[] p : g) {
                        nos.append(nos.length() == 0 ? "" : ", ").append("旧#").append(p[0].no).append("→新#")
                                .append(p[1].no).append("(結果").append(p[0].get(Layout.D_RESULT)).append(')');
                    }
                    r.findings.add(Finding.general(Level.WARN, BOTH, code,
                            "【要確認】照合キーが同一で振替結果の異なるデータがあります。自由使用欄以外で区別できない場合は"
                                    + "出現順で対応付けています: " + MediaComparator.summary(g.get(0)[0]) + " ／ " + nos));
                }
            }

            // ---- トレーラ ----
            Rec ot = bp.oldBlock.trailer;
            Rec nt = bp.newBlock.trailer;
            long oOkC = ot.num(Layout.T_OK_COUNT), oOkA = ot.num(Layout.T_OK_AMOUNT);
            long oNgC = ot.num(Layout.T_NG_COUNT), oNgA = ot.num(Layout.T_NG_AMOUNT);
            boolean oldTrailerValid = oOkC >= 0 && oOkA >= 0 && oNgC >= 0 && oNgA >= 0;
            if (oldTrailerValid && oOkC + oNgC == 0 && !bp.pairs.isEmpty()) {
                r.findings.add(Finding.general(Level.WARN, BOTH, code,
                        "旧媒体トレーラの振替済件数・振替不能件数がともに 0 です。"
                                + "金融機関から返却された媒体（結果入り）であることを確認してください。"));
            } else if (!oldTrailerValid || oOkC != okC || oOkA != okA || oNgC != ngC || oNgA != ngA) {
                r.findings.add(Finding.general(Level.WARN, BOTH, code,
                        "旧媒体トレーラの振替済／不能欄が明細の集計と一致しません（トレーラ: 済 " + oOkC + "件 " + oOkA
                                + "円・不能 " + oNgC + "件 " + oNgA + "円 ／ 明細集計: 済 " + okC + "件 " + okA
                                + "円・不能 " + ngC + "件 " + ngA + "円）。"));
            }
            if (mode == TrailerMode.RECALC) {
                put(out, allowed, enc, nt, Layout.T_OK_COUNT, zero(okC, 6));
                put(out, allowed, enc, nt, Layout.T_OK_AMOUNT, zero(okA, 12));
                put(out, allowed, enc, nt, Layout.T_NG_COUNT, zero(ngC, 6));
                put(out, allowed, enc, nt, Layout.T_NG_AMOUNT, zero(ngA, 12));
            } else if (mode == TrailerMode.COPY) {
                if (!oldTrailerValid) {
                    r.findings.add(Finding.general(Level.ERROR, BOTH, code,
                            "旧媒体トレーラの振替済／不能欄が数字でないため転記できません。"));
                } else {
                    put(out, allowed, enc, nt, Layout.T_OK_COUNT, ot.get(Layout.T_OK_COUNT));
                    put(out, allowed, enc, nt, Layout.T_OK_AMOUNT, ot.get(Layout.T_OK_AMOUNT));
                    put(out, allowed, enc, nt, Layout.T_NG_COUNT, ot.get(Layout.T_NG_COUNT));
                    put(out, allowed, enc, nt, Layout.T_NG_AMOUNT, ot.get(Layout.T_NG_AMOUNT));
                }
            }
            log.info("委託者 " + bp.oldBlock.label() + ": 反映 " + bp.pairs.size() + " 件（振替済 " + okC + " 件 "
                    + okA + " 円 ／ 振替不能 " + ngC + " 件 " + ngA + " 円）");
        }

        if (r.count(Level.ERROR) > 0) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "",
                    "エラーがあるため、振替結果の反映を中止しました（出力ファイルは作成しません）。"));
            return r;
        }

        // ---- 出力内容の自己検証 ----
        String err = verify(oldM, newM, out, allowed, baseOpt, mode);
        if (err != null) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "", "出力内容の検証に失敗したため中止しました: " + err));
            return r;
        }
        log.info("出力検証OK: 新媒体との差分は振替結果コード" + (mode == TrailerMode.NONE ? "" : "とトレーラの振替済／不能欄")
                + "のみで、全データの振替結果コードが旧媒体と一致しています。");
        r.output = out;
        return r;
    }

    private static String verify(MediaFile oldM, MediaFile newM, byte[] out, BitSet allowed, CompareOptions baseOpt,
            TrailerMode mode) {
        if (out.length != newM.raw.length) return "出力サイズが新媒体と異なります。";
        for (int i = 0; i < out.length; i++) {
            if (out[i] != newM.raw[i] && !allowed.get(i)) return "想定外の位置(" + i + "バイト目)が変更されています。";
        }
        MediaFile outM;
        try {
            outM = MediaFile.parse("出力", out);
        } catch (MediaFormatException e) {
            return e.getMessage();
        }
        CompareOptions vo = baseOpt.withoutResultFields();
        vo.compared.add(Layout.D_RESULT);
        if (mode == TrailerMode.COPY) {
            vo.compared.add(Layout.T_OK_COUNT);
            vo.compared.add(Layout.T_OK_AMOUNT);
            vo.compared.add(Layout.T_NG_COUNT);
            vo.compared.add(Layout.T_NG_AMOUNT);
        }
        CompareResult cr = MediaComparator.compare(oldM, outM, vo);
        if (!cr.isEquivalent()) {
            for (Finding f : cr.findings) {
                if (f.level == Level.ERROR) return "旧媒体と出力が一致しません: " + f.toLogLine();
            }
        }
        return null;
    }

    private static void put(byte[] out, BitSet allowed, Encoding enc, Rec rec, FieldDef f, String value) {
        if (value.length() != f.length) {
            throw new IllegalStateException(f + " の桁あふれ: " + value);
        }
        byte[] b = enc.encode(value);
        int pos = rec.offset + f.offset;
        System.arraycopy(b, 0, out, pos, b.length);
        allowed.set(pos, pos + b.length);
    }

    private static String zero(long v, int len) {
        String s = Long.toString(v);
        if (s.length() > len) throw new IllegalStateException("桁あふれ: " + v);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < len; i++) sb.append('0');
        return sb.append(s).toString();
    }
}
