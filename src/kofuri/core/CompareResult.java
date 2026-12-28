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

    public final List<Finding> findings = new ArrayList<>();
    public final List<BlockPair> blockPairs = new ArrayList<>();
    boolean encodingDiffers;
    public int matchedRecords;
    public int onlyOld;
    public int onlyNew;
    public int fieldDiffs;

    public int count(Log.Level lv) {
        int c = 0;
        for (Finding f : findings) {
            if (f.level == lv) c++;
        }
        return c;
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
