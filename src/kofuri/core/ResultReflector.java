package kofuri.core;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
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
        public final FindingList findings = new FindingList();
        /** 反映後の媒体。エラーで中止した場合は null。 */
        public byte[] output;
        public int reflected;
        /** 区別できず振替結果が分かれていたため、反映しなかった（新媒体のままにした）明細の件数。 */
        public int skipped;
        /** 結果コード別 {件数, 金額}。 */
        public final Map<Character, long[]> stats = new TreeMap<>();

        public int count(Level lv) {
            return findings.total(lv);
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
        CompareOptions opt = baseOpt.forReflection();

        log.info("反映前照合: 振替結果コードとトレーラの振替済／不能欄を除いて新旧の同値確認を行います。");
        r.compare = MediaComparator.compare(oldM, newM, opt);
        r.findings.addAll(r.compare.findings);
        if (!r.compare.isEquivalent()) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "",
                    "新旧媒体が同値でないため、振替結果の反映を中止しました（出力ファイルは作成しません）。"));
            return r;
        }

        if (r.compare.blockPairs.isEmpty()) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "",
                    "新旧の媒体に共通する委託者がないため、反映できません。入力媒体の選択を確認してください。"));
            return r;
        }

        // pickBlock と同じ判定条件で複数の候補があると、出現順だけでは反映先を確定できない。
        List<FieldDef> headerFields = new ArrayList<>();
        List<FieldDef> dataFields = new ArrayList<>();
        for (FieldDef f : opt.compared) {
            if (f.rec == FieldDef.RecType.HEADER && f != Layout.H_CODE_KUBUN) headerFields.add(f);
            if (f.rec == FieldDef.RecType.DATA) dataFields.add(f);
        }
        Set<String> blocks = new HashSet<>();
        // 区別できず結果が分かれているため反映しない明細（旧媒体側のレコード）
        Set<Rec> skip = new HashSet<>();
        for (BlockPair bp : r.compare.blockPairs) {
            Block b = bp.oldBlock;
            String id = MediaComparator.signature(b.header, headerFields)
                    + b.trailer.get(Layout.T_TOTAL_COUNT) + b.trailer.get(Layout.T_TOTAL_AMOUNT);
            if (!blocks.add(id)) {
                r.findings.add(Finding.general(Level.ERROR, BOTH, b.consignorCode(),
                        "ヘッダと合計が同一のブロックが複数あり、反映先を確定できません。"));
            }
            if (!"91".equals(b.header.get(Layout.H_SHUBETSU))) {
                r.findings.add(Finding.general(Level.ERROR, BOTH, b.consignorCode(), "口座振替媒体ではありません。"));
            }
            // 比較対象項目がすべて同じで区別できない明細（同一口座・同一金額の複数契約など）の中で
            // 振替結果が分かれている場合、どちらに付けるべきか判断できない。
            // その明細は新媒体のまま一切変更せず、警告として知らせて残りの反映を続ける。
            for (List<Rec[]> group : bp.duplicateGroups) {
                Map<String, List<Rec[]>> same = new java.util.LinkedHashMap<>();
                for (Rec[] pair : group) {
                    same.computeIfAbsent(MediaComparator.signature(pair[0], dataFields), k -> new ArrayList<>())
                            .add(pair);
                }
                for (List<Rec[]> sub : same.values()) {
                    boolean differ = false;
                    for (Rec[] pair : sub) {
                        if (!pair[0].get(Layout.D_RESULT).equals(sub.get(0)[0].get(Layout.D_RESULT))) differ = true;
                    }
                    if (!differ) continue;
                    StringBuilder olds = new StringBuilder();
                    List<Integer> newNos = new ArrayList<>();
                    for (Rec[] pair : sub) {
                        skip.add(pair[0]);
                        olds.append(olds.length() == 0 ? "" : "、").append("旧#").append(pair[0].no).append("(結果")
                                .append(pair[0].get(Layout.D_RESULT)).append(')');
                        newNos.add(pair[1].no);
                    }
                    java.util.Collections.sort(newNos);
                    StringBuilder news = new StringBuilder();
                    for (int no : newNos) news.append(news.length() == 0 ? "" : "、").append("新#").append(no);
                    r.findings.add(new Finding(Level.WARN, BOTH, b.consignorCode(), sub.get(0)[0].type.label,
                            sub.get(0)[0].no, null, null, null, null,
                            "【要確認】区別できない明細の振替結果が異なるため、該当 " + sub.size()
                                    + " 件は反映していません（新媒体のまま変更なし）。旧媒体: " + olds + " ／ 新媒体の該当明細: "
                                    + news).withDetail("／ " + MediaComparator.summary(sub.get(0)[0])));
                }
            }
        }
        if (r.count(Level.ERROR) > 0) return r;

        byte[] out = newM.raw.clone();
        BitSet allowed = new BitSet(out.length);
        Encoding enc = newM.encoding;

        for (BlockPair bp : r.compare.blockPairs) {
            String code = bp.oldBlock.consignorCode();
            long okC = 0, okA = 0, ngC = 0, ngA = 0;     // 旧媒体の明細の集計（旧トレーラの検査用）
            long wOkC = 0, wOkA = 0, wNgC = 0, wNgA = 0; // 出力する明細の集計（トレーラ再集計用）

            for (Rec[] p : bp.pairs) {
                Rec o = p[0];
                Rec n = p[1];
                char rc = o.get(Layout.D_RESULT).charAt(0);
                char cur = n.get(Layout.D_RESULT).charAt(0);
                if (rc < '0' || rc > '9') {
                    r.findings.add(new Finding(Level.ERROR, BOTH, code, o.type.label, o.no, n.no,
                            Layout.D_RESULT.name, String.valueOf(rc), String.valueOf(cur),
                            "旧媒体の振替結果コードが数字ではありません。").withDetail(MediaComparator.summary(o)));
                    continue;
                }
                if ("0123489".indexOf(rc) < 0) {
                    r.findings.add(new Finding(Level.ERROR, BOTH, code, o.type.label, o.no, n.no,
                            Layout.D_RESULT.name, String.valueOf(rc), String.valueOf(cur),
                            "全銀規定外の振替結果コードです。").withDetail(MediaComparator.summary(o)));
                }
                if (cur != '0' && cur != ' ') {
                    r.findings.add(new Finding(Level.ERROR, BOTH, code, o.type.label, o.no, n.no,
                            Layout.D_RESULT.name, String.valueOf(rc), String.valueOf(cur),
                            "新媒体に既に振替結果コードが設定されています。").withDetail(MediaComparator.summary(o)));
                }
                long amt = n.num(Layout.D_KINGAKU);
                if (rc == '0') {
                    okC++;
                    okA += amt;
                } else {
                    ngC++;
                    ngA += amt;
                }
                if (skip.contains(o)) {
                    // 反映しない明細: 新媒体のバイトに触れない。出力上は新媒体の結果コード（0 または空白）のまま
                    r.skipped++;
                    wOkC++;
                    wOkA += amt;
                    continue;
                }
                int pos = n.offset + Layout.D_RESULT.offset;
                out[pos] = enc.encode(rc);
                allowed.set(pos);
                r.reflected++;

                long[] st = r.stats.computeIfAbsent(rc, k -> new long[2]);
                st[0]++;
                st[1] += amt;
                if (rc == '0') {
                    wOkC++;
                    wOkA += amt;
                } else {
                    wNgC++;
                    wNgA += amt;
                }
            }

            // ---- トレーラ ----
            Rec ot = bp.oldBlock.trailer;
            Rec nt = bp.newBlock.trailer;
            long oOkC = ot.num(Layout.T_OK_COUNT), oOkA = ot.num(Layout.T_OK_AMOUNT);
            long oNgC = ot.num(Layout.T_NG_COUNT), oNgA = ot.num(Layout.T_NG_AMOUNT);
            boolean oldTrailerValid = oOkC >= 0 && oOkA >= 0 && oNgC >= 0 && oNgA >= 0;
            if (!oldTrailerValid || oOkC != okC || oOkA != okA || oNgC != ngC || oNgA != ngA) {
                r.findings.add(Finding.general(Level.ERROR, BOTH, code,
                        "旧媒体の振替済／不能集計が明細と一致しません。金融機関の返却媒体を指定してください。"));
                continue;
            }
            for (FieldDef f : List.of(Layout.T_OK_COUNT, Layout.T_OK_AMOUNT, Layout.T_NG_COUNT, Layout.T_NG_AMOUNT)) {
                if (!nt.get(f).isBlank() && nt.num(f) != 0) {
                    r.findings.add(Finding.general(Level.ERROR, BOTH, code,
                            "新媒体の振替済／不能欄が未設定ではありません。依頼媒体を指定してください。"));
                    break;
                }
            }
            if (mode == TrailerMode.RECALC) {
                // 出力する明細と整合する値を書く（反映しなかった明細は新媒体の結果コードのまま＝振替済側に数える）
                put(out, allowed, enc, nt, Layout.T_OK_COUNT, zero(wOkC, 6));
                put(out, allowed, enc, nt, Layout.T_OK_AMOUNT, zero(wOkA, 12));
                put(out, allowed, enc, nt, Layout.T_NG_COUNT, zero(wNgC, 6));
                put(out, allowed, enc, nt, Layout.T_NG_AMOUNT, zero(wNgA, 12));
            } else if (mode == TrailerMode.COPY) {
                put(out, allowed, enc, nt, Layout.T_OK_COUNT, ot.get(Layout.T_OK_COUNT));
                put(out, allowed, enc, nt, Layout.T_OK_AMOUNT, ot.get(Layout.T_OK_AMOUNT));
                put(out, allowed, enc, nt, Layout.T_NG_COUNT, ot.get(Layout.T_NG_COUNT));
                put(out, allowed, enc, nt, Layout.T_NG_AMOUNT, ot.get(Layout.T_NG_AMOUNT));
            }
        }

        if (r.count(Level.ERROR) > 0) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "",
                    "エラーがあるため、振替結果の反映を中止しました（出力ファイルは作成しません）。"));
            return r;
        }

        // ---- 出力内容の自己検証 ----
        String err = verify(r.compare, newM, out, allowed, mode, skip);
        if (err != null) {
            r.findings.add(Finding.general(Level.ERROR, BOTH, "", "出力内容の検証に失敗したため中止しました: " + err));
            return r;
        }
        log.info("出力検証OK: 新媒体との差分は振替結果コード" + (mode == TrailerMode.NONE ? "" : "とトレーラの振替済／不能欄")
                + "のみで、全データの振替結果コードが旧媒体と一致しています。");
        r.output = out;
        return r;
    }

    private static String verify(CompareResult matched, MediaFile newM, byte[] out, BitSet allowed,
            TrailerMode mode, Set<Rec> skip) {
        if (out.length != newM.raw.length) return "出力サイズが新媒体と異なります。";
        for (int i = 0; i < out.length; i++) {
            if (out[i] != newM.raw[i] && !allowed.get(i)) return "想定外の位置(" + i + "バイト目)が変更されています。";
        }
        // 再照合で別のペアに組み替えず、確定した各転記先の実バイトを検証する。
        Encoding enc = newM.encoding;
        for (BlockPair bp : matched.blockPairs) {
            long paid = 0, paidAmount = 0, failed = 0, failedAmount = 0;
            for (Rec[] pair : bp.pairs) {
                int pos = pair[1].offset;
                String rc = enc.decode(out, pos + Layout.D_RESULT.offset, 1);
                if (skip.contains(pair[0])) {
                    // 反映しない明細は新媒体のまま
                    if (!rc.equals(pair[1].get(Layout.D_RESULT))) return "反映しないはずの明細が変更されています。";
                } else if (!rc.equals(pair[0].get(Layout.D_RESULT))) {
                    return "転記先の結果コードが一致しません。";
                }
                long amount = Rec.parseNum(enc.decode(out, pos + Layout.D_KINGAKU.offset, Layout.D_KINGAKU.length));
                if (amount < 0 || amount != pair[0].num(Layout.D_KINGAKU)) return "明細金額が一致しません。";
                if ("0".equals(rc) || " ".equals(rc)) {
                    paid++;
                    paidAmount += amount;
                } else {
                    failed++;
                    failedAmount += amount;
                }
            }
            Rec t = bp.newBlock.trailer;
            Rec check = new Rec(t.no, t.offset, t.type, enc.decode(out, t.offset, Layout.RECORD_LENGTH));
            if (mode == TrailerMode.RECALC) {
                if (check.num(Layout.T_OK_COUNT) != paid || check.num(Layout.T_OK_AMOUNT) != paidAmount
                        || check.num(Layout.T_NG_COUNT) != failed || check.num(Layout.T_NG_AMOUNT) != failedAmount) {
                    return "出力トレーラと出力明細の集計が一致しません。";
                }
            } else if (mode == TrailerMode.COPY) {
                Rec ot = bp.oldBlock.trailer;
                for (FieldDef f : List.of(Layout.T_OK_COUNT, Layout.T_OK_AMOUNT, Layout.T_NG_COUNT,
                        Layout.T_NG_AMOUNT)) {
                    if (!check.get(f).equals(ot.get(f))) return "出力トレーラが旧媒体のトレーラと一致しません。";
                }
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
