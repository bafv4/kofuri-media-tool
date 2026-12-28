package kofuri.core;

import java.util.ArrayList;
import java.util.Collection;

/**
 * 検出事項の一覧。メモリを使い切らないよう、保持するのは種別（エラー・警告・情報）ごとに
 * 先頭 {@link #KEEP_PER_LEVEL} 件までとし、それを超えた分は件数だけを数える。
 * 判定（同値かどうか、反映を中止するか）は保持件数ではなく全件数で行う。
 */
public final class FindingList extends ArrayList<Finding> {
    private static final long serialVersionUID = 1L;
    public static final int KEEP_PER_LEVEL = 5000;

    private final int[] total = new int[Log.Level.values().length];
    private final int[] kept = new int[Log.Level.values().length];

    @Override
    public boolean add(Finding f) {
        int i = f.level.ordinal();
        total[i]++;
        if (kept[i] >= KEEP_PER_LEVEL) return false;
        kept[i]++;
        return super.add(f);
    }

    @Override
    public boolean addAll(Collection<? extends Finding> c) {
        for (Finding f : c) add(f);
        if (c instanceof FindingList) {
            // 相手側で保持されなかった分も件数には含める
            FindingList o = (FindingList) c;
            for (int i = 0; i < total.length; i++) total[i] += o.total[i] - o.kept[i];
        }
        return !c.isEmpty();
    }

    /** その種別の全件数（保持していない分を含む）。 */
    public int total(Log.Level lv) {
        return total[lv.ordinal()];
    }

    /** 一覧に保持していない件数。 */
    public int omitted() {
        int n = 0;
        for (int i = 0; i < total.length; i++) n += total[i] - kept[i];
        return n;
    }
}
