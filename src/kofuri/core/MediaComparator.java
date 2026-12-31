package kofuri.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import kofuri.core.CompareResult.BlockPair;
import kofuri.core.FieldDef.RecType;
import kofuri.core.Log.Level;

/**
 * 新旧媒体の同値確認。
 * <p>
 * ブロック（委託者）は委託者コードで、データレコードは照合キー項目で対応付ける
 * （並び順には依存しない）。対応付けたうえで比較対象項目を1項目ずつ比較する。
 */
public final class MediaComparator {

    private static final String BOTH = "旧⇔新";

    private MediaComparator() {
    }

    public static CompareResult compare(MediaFile oldM, MediaFile newM, CompareOptions opt) {
        CompareResult res = new CompareResult();

        res.findings.addAll(oldM.validate("旧"));
        res.findings.addAll(newM.validate("新"));

        res.encodingDiffers = oldM.encoding != newM.encoding;
        if (oldM.encoding != newM.encoding) {
            res.findings.add(Finding.general(Level.WARN, BOTH, "", "文字コードが異なります（旧=" + oldM.encoding.label
                    + " 新=" + newM.encoding.label + "）。内容は文字に復号して比較します。"));
        }
        if (oldM.lineDelimited != newM.lineDelimited) {
            res.findings.add(Finding.general(Level.WARN, BOTH, "",
                    "改行の有無が異なります（旧=" + (oldM.lineDelimited ? "あり" : "なし") + " 新="
                            + (newM.lineDelimited ? "あり" : "なし") + "）。"));
        }
        // 振替結果反映では、片方にしかない委託者は警告にとどめ、両方にある委託者だけを対象にする
        Level unmatched = opt.unmatchedBlocksAsWarning ? Level.WARN : Level.ERROR;
        if (oldM.blocks.size() != newM.blocks.size()) {
            res.findings.add(Finding.general(unmatched, BOTH, "", "委託者(ヘッダ～トレーラ)の数が異なります（旧="
                    + oldM.blocks.size() + " 新=" + newM.blocks.size() + "）。"));
        }

        // ---- ブロックの対応付け（委託者コード。同一コードが複数ある場合は出現順） ----
        Map<String, List<Block>> newByCode = new LinkedHashMap<>();
        for (Block b : newM.blocks) {
            newByCode.computeIfAbsent(b.consignorCode(), k -> new ArrayList<>()).add(b);
        }
        boolean blockOrderSame = true;
        int lastNewIndex = 0;
        for (Block ob : oldM.blocks) {
            List<Block> cand = newByCode.get(ob.consignorCode());
            if (cand == null || cand.isEmpty()) {
                res.findings.add(new Finding(unmatched, BOTH, ob.consignorCode(), RecType.HEADER.label,
                        ob.header.no, null, null, null, null,
                        "旧媒体にのみ存在する委託者です（データ " + ob.data.size() + " 件）。"
                                + (opt.unmatchedBlocksAsWarning ? "この委託者の振替結果は反映先がないため、出力に含まれません。"
                                        : "")));
                res.onlyOld += ob.data.size();
                res.onlyOldBlocks++;
                continue;
            }
            Block nb = pickBlock(ob, cand, opt);
            cand.remove(nb);
            if (nb.index < lastNewIndex) blockOrderSame = false;
            lastNewIndex = nb.index;
            BlockPair bp = new BlockPair(ob, nb);
            res.blockPairs.add(bp);
            compareBlock(bp, opt, res);
        }
        for (List<Block> rest : newByCode.values()) {
            for (Block nb : rest) {
                res.findings.add(new Finding(unmatched, BOTH, nb.consignorCode(), RecType.HEADER.label, null,
                        nb.header.no, null, null, null,
                        "新媒体にのみ存在する委託者です（データ " + nb.data.size() + " 件）。"
                                + (opt.unmatchedBlocksAsWarning ? "この委託者には振替結果を反映していません（新媒体のまま変更なし）。"
                                        : "")));
                res.onlyNew += nb.data.size();
                res.onlyNewBlocks++;
            }
        }
        if (!blockOrderSame) {
            res.findings.add(Finding.general(Level.WARN, BOTH, "", "委託者の並び順が新旧で異なります。"));
        }
        return res;
    }

    /**
     * 同じ委託者コードのブロックが複数ある場合、ヘッダの比較対象項目と合計件数・合計金額が
     * 一致するものを優先して選ぶ。なければ出現順。
     */
    /** ゆうちょ銀行の金融機関コード。 */
    static final String YUCHO_BANK_CODE = "9900";

    /** 新旧ともヘッダの取引銀行番号がゆうちょ銀行か。 */
    private static boolean isYucho(Block ob, Block nb) {
        return YUCHO_BANK_CODE.equals(ob.header.get(Layout.H_BANK_CODE))
                && YUCHO_BANK_CODE.equals(nb.header.get(Layout.H_BANK_CODE));
    }

    private static Block pickBlock(Block ob, List<Block> cand, CompareOptions opt) {
        if (cand.size() > 1) {
            for (Block nb : cand) {
                boolean same = ob.trailer.get(Layout.T_TOTAL_COUNT).equals(nb.trailer.get(Layout.T_TOTAL_COUNT))
                        && ob.trailer.get(Layout.T_TOTAL_AMOUNT).equals(nb.trailer.get(Layout.T_TOTAL_AMOUNT));
                for (FieldDef f : Layout.fieldsOf(RecType.HEADER)) {
                    if (f != Layout.H_CODE_KUBUN && !(f == Layout.H_KOUZA && isYucho(ob, nb))
                            && opt.compared.contains(f) && !ob.header.get(f).equals(nb.header.get(f))) {
                        same = false;
                    }
                }
                if (same) return nb;
            }
        }
        return cand.get(0);
    }

    private static void compareBlock(BlockPair bp, CompareOptions opt, CompareResult res) {
        Block ob = bp.oldBlock;
        Block nb = bp.newBlock;
        String code = ob.consignorCode();

        // 文字コードが異なる場合、コード区分の相違は当然なので項目差異としては扱わない（別途警告済み）
        boolean encDiffer = ob.header.get(Layout.H_CODE_KUBUN).equals(nb.header.get(Layout.H_CODE_KUBUN)) ? false
                : res.encodingDiffers;
        java.util.Set<FieldDef> headerSkip = new java.util.HashSet<>();
        if (encDiffer) headerSkip.add(Layout.H_CODE_KUBUN);
        // ゆうちょ銀行（取引銀行番号 9900）はヘッダの口座番号(委託者)に決まりがないため、
        // 新旧で違っても差異とはせず、情報として知らせる。
        if (isYucho(ob, nb)) {
            headerSkip.add(Layout.H_KOUZA);
            String ov = ob.header.get(Layout.H_KOUZA);
            String nv = nb.header.get(Layout.H_KOUZA);
            if (opt.compared.contains(Layout.H_KOUZA) && !ov.equals(nv)) {
                res.findings.add(new Finding(Level.INFO, BOTH, code, RecType.HEADER.label, ob.header.no,
                        nb.header.no, Layout.H_KOUZA.name, ov, nv,
                        "値が異なりますが、ゆうちょ銀行（取引銀行番号 " + YUCHO_BANK_CODE + "）のため差異としません。"));
            }
        }
        compareFields(ob.header, nb.header, opt, code, res, headerSkip);

        List<FieldDef> dataCompared = new ArrayList<>();
        for (FieldDef f : Layout.fieldsOf(RecType.DATA)) {
            if (opt.compared.contains(f) || opt.keys.contains(f)) dataCompared.add(f);
        }

        Map<String, List<Rec>> og = group(ob.data, opt);
        Map<String, List<Rec>> ng = group(nb.data, opt);

        for (Map.Entry<String, List<Rec>> e : og.entrySet()) {
            List<Rec> ol = e.getValue();
            List<Rec> nl = ng.remove(e.getKey());
            if (nl == null) nl = new ArrayList<>();
            List<Rec[]> groupPairs = new ArrayList<>();

            // 1) 比較対象項目がすべて一致するもの同士を優先して対応付け
            List<Rec> oRest = new ArrayList<>();
            List<Rec> nRest = new ArrayList<>();
            if (ol.size() == 1 && nl.size() == 1) {
                groupPairs.add(new Rec[] {ol.get(0), nl.get(0)});
            } else {
                Map<String, ArrayDeque<Rec>> index = new HashMap<>();
                for (Rec n : nl) {
                    index.computeIfAbsent(signature(n, dataCompared), k -> new ArrayDeque<>()).add(n);
                }
                Set<Rec> used = new HashSet<>();
                for (Rec o : ol) {
                    ArrayDeque<Rec> matches = index.get(signature(o, dataCompared));
                    if (matches == null || matches.isEmpty()) {
                        oRest.add(o);
                    } else {
                        Rec hit = matches.removeFirst();
                        used.add(hit);
                        groupPairs.add(new Rec[] {o, hit});
                    }
                }
                for (Rec n : nl) if (!used.contains(n)) nRest.add(n);
            }
            // 2) 残りは出現順に対応付け
            int m = Math.min(oRest.size(), nRest.size());
            for (int i = 0; i < m; i++) groupPairs.add(new Rec[] {oRest.get(i), nRest.get(i)});
            for (int i = m; i < oRest.size(); i++) {
                Rec o = oRest.get(i);
                res.onlyOld++;
                res.findings.add(new Finding(Level.ERROR, BOTH, code, RecType.DATA.label, o.no, null, null, null,
                        null, "旧媒体にのみ存在するデータです。").withDetail(summary(o)));
            }
            for (int i = m; i < nRest.size(); i++) {
                Rec n = nRest.get(i);
                res.onlyNew++;
                res.findings.add(new Finding(Level.ERROR, BOTH, code, RecType.DATA.label, null, n.no, null, null,
                        null, "新媒体にのみ存在するデータです。").withDetail(summary(n)));
            }
            groupPairs.sort(Comparator.comparingInt(p -> p[0].no));
            bp.pairs.addAll(groupPairs);
            if (groupPairs.size() > 1) bp.duplicateGroups.add(groupPairs);
        }
        for (List<Rec> rest : ng.values()) {
            for (Rec n : rest) {
                res.onlyNew++;
                res.findings.add(new Finding(Level.ERROR, BOTH, code, RecType.DATA.label, null, n.no, null, null,
                        null, "新媒体にのみ存在するデータです。").withDetail(summary(n)));
            }
        }

        bp.pairs.sort(Comparator.comparingInt(p -> p[0].no));
        boolean sameOrder = true;
        int last = 0;
        for (Rec[] p : bp.pairs) {
            res.matchedRecords++;
            if (p[1].no < last) sameOrder = false;
            last = p[1].no;
            compareFields(p[0], p[1], opt, code, res, opt.keys);
        }
        if (!sameOrder) {
            res.findings.add(Finding.general(Level.WARN, BOTH, code,
                    "データレコードの並び順が新旧で異なります（照合キーで対応付けて比較しました）。"));
        }
        if (!bp.duplicateGroups.isEmpty()) {
            res.findings.add(Finding.general(Level.INFO, BOTH, code, "照合キーが重複するデータが "
                    + bp.duplicateGroups.size() + " 組あります（内容一致を優先し、残りは出現順で対応付けました）。"));
        }

        compareFields(ob.trailer, nb.trailer, opt, code, res, null);
    }

    private static void compareFields(Rec o, Rec n, CompareOptions opt, String code, CompareResult res,
            java.util.Set<FieldDef> skip) {
        for (FieldDef f : Layout.fieldsOf(o.type)) {
            if (!opt.compared.contains(f)) continue;
            if (skip != null && skip.contains(f)) continue;
            String ov = o.get(f);
            String nv = n.get(f);
            if (!ov.equals(nv)) {
                res.fieldDiffs++;
                res.fieldDiffCounts.merge(f.toString(), 1, Integer::sum);
                res.findings.add(new Finding(Level.ERROR, BOTH, code, o.type.label, o.no, n.no, f.name, ov, nv,
                        "値が異なります。").withDetail(o.type == RecType.DATA ? summary(o) : null));
            }
        }
    }

    private static Map<String, List<Rec>> group(List<Rec> recs, CompareOptions opt) {
        Map<String, List<Rec>> m = new LinkedHashMap<>();
        for (Rec r : recs) {
            StringBuilder sb = new StringBuilder();
            for (FieldDef f : opt.keys) sb.append(r.get(f)).append('\u0001');
            m.computeIfAbsent(sb.toString(), k -> new ArrayList<>()).add(r);
        }
        return m;
    }

    static String signature(Rec r, List<FieldDef> fields) {
        StringBuilder sb = new StringBuilder();
        for (FieldDef f : fields) sb.append(r.get(f)).append('\u0001');
        return sb.toString();
    }

    /** データレコードを人が識別するための要約。 */
    public static String summary(Rec d) {
        return d.get(Layout.D_BANK_CODE) + "-" + d.get(Layout.D_BRANCH_CODE) + " 種目" + d.get(Layout.D_YOKIN_SHUMOKU)
                + " 口座" + d.get(Layout.D_KOUZA) + " " + d.get(Layout.D_YOKINSHA_NAME).trim() + " 金額"
                + d.get(Layout.D_KINGAKU);
    }
}
