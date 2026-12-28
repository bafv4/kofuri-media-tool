package kofuri.core;

import java.util.ArrayList;
import java.util.List;

/** 新旧照合の結果。 */
public final class CompareResult {

    /** 対応付けられた新旧ブロック（委託者）。 */
    public static final class BlockPair {
        public final Block oldBlock;
        public final Block newBlock;
        /** 対応付けられたデータレコード {旧, 新}。旧媒体の出現順。 */
        public final List<Rec[]> pairs = new ArrayList<>();
        /** 照合キーが重複していたグループ（旧媒体側のレコード）。 */
        public final List<List<Rec[]>> duplicateGroups = new ArrayList<>();

        BlockPair(Block o, Block n) {
            this.oldBlock = o;
            this.newBlock = n;
        }
    }

    public final FindingList findings = new FindingList();
    /** 項目ごとの差異件数（項目名 → 件数）。全件が同じ項目で違う、といった傾向をつかむためのもの。 */
    public final java.util.Map<String, Integer> fieldDiffCounts = new java.util.LinkedHashMap<>();
    public final List<BlockPair> blockPairs = new ArrayList<>();
    boolean encodingDiffers;
    /** 旧媒体にしかない委託者（ブロック）の数。 */
    public int onlyOldBlocks;
    /** 新媒体にしかない委託者（ブロック）の数。 */
    public int onlyNewBlocks;
    public int matchedRecords;
    public int onlyOld;
    public int onlyNew;
    public int fieldDiffs;

    public int count(Log.Level lv) {
        return findings.total(lv);
    }

    public int errors() {
        return count(Log.Level.ERROR);
    }

    public int warnings() {
        return count(Log.Level.WARN);
    }

    /** 差異（エラー）がなければ同値。 */
    public boolean isEquivalent() {
        return errors() == 0;
    }
}
