package kofuri.core;

import java.util.ArrayList;
import java.util.Collection;

/** 巨大な差異一覧がヒープを使い切る前に中断する。エラーの切り捨てによる誤判定を防ぐ。 */
final class FindingList extends ArrayList<Finding> {
    private static final long serialVersionUID = 1L;
    private static final int LIMIT = 20000;

    private void checkCapacity(int added) {
        if (added > LIMIT - size()) {
            throw new Operations.LimitException("差異・警告等が2万件を超えました。入力媒体と比較設定を確認してください。");
        }
    }

    @Override
    public boolean add(Finding finding) {
        checkCapacity(1);
        return super.add(finding);
    }

    @Override
    public boolean addAll(Collection<? extends Finding> findings) {
        checkCapacity(findings.size());
        return super.addAll(findings);
    }
}
