package kofuri.core;

import java.util.ArrayList;
import java.util.List;

/** ヘッダ～トレーラの1まとまり（委託者1件分）。マルチ媒体では複数存在する。 */
public final class Block {
    /** ファイル内の出現順（1始まり）。 */
    public final int index;
    public final Rec header;
    public final List<Rec> data = new ArrayList<>();
    public Rec trailer;

    Block(int index, Rec header) {
        this.index = index;
        this.header = header;
    }

    public String consignorCode() {
        return header.get(Layout.H_ITAKUSHA_CODE);
    }

    public String label() {
        return consignorCode() + " " + header.get(Layout.H_ITAKUSHA_NAME).trim();
    }
}
