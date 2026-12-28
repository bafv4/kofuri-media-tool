package kofuri.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import kofuri.core.FieldDef.RecType;

/**
 * 全銀協規定フォーマット（預金口座振替・固定長120バイト）のレコードレイアウト。
 */
public final class Layout {

    public static final int RECORD_LENGTH = 120;

    private static final List<FieldDef> all = new ArrayList<>();
    private static RecType curRec;
    private static int curOff;

    private static void begin(RecType t) {
        curRec = t;
        curOff = 0;
    }

    private static FieldDef n(String name, int len) {
        return add(name, len, true);
    }

    private static FieldDef c(String name, int len) {
        return add(name, len, false);
    }

    private static FieldDef add(String name, int len, boolean numeric) {
        FieldDef f = new FieldDef(curRec, name, curOff, len, numeric);
        curOff += len;
        all.add(f);
        return f;
    }

    private static void end() {
        if (curOff != RECORD_LENGTH) throw new IllegalStateException(curRec + " length=" + curOff);
    }

    // ---- ヘッダレコード ----
    static { begin(RecType.HEADER); }
    public static final FieldDef H_KUBUN = n("データ区分", 1);
    public static final FieldDef H_SHUBETSU = n("種別コード", 2);
    public static final FieldDef H_CODE_KUBUN = n("コード区分", 1);
    public static final FieldDef H_ITAKUSHA_CODE = n("委託者コード", 10);
    public static final FieldDef H_ITAKUSHA_NAME = c("委託者名", 40);
    public static final FieldDef H_HIKIOTOSHI_BI = n("引落日", 4);
    public static final FieldDef H_BANK_CODE = n("取引銀行番号", 4);
    public static final FieldDef H_BANK_NAME = c("取引銀行名", 15);
    public static final FieldDef H_BRANCH_CODE = n("取引支店番号", 3);
    public static final FieldDef H_BRANCH_NAME = c("取引支店名", 15);
    public static final FieldDef H_YOKIN_SHUMOKU = n("預金種目(委託者)", 1);
    public static final FieldDef H_KOUZA = n("口座番号(委託者)", 7);
    public static final FieldDef H_DUMMY = c("ダミー", 17);
    static { end(); }

    // ---- データレコード ----
    static { begin(RecType.DATA); }
    public static final FieldDef D_KUBUN = n("データ区分", 1);
    public static final FieldDef D_BANK_CODE = n("引落銀行番号", 4);
    public static final FieldDef D_BANK_NAME = c("引落銀行名", 15);
    public static final FieldDef D_BRANCH_CODE = n("引落支店番号", 3);
    public static final FieldDef D_BRANCH_NAME = c("引落支店名", 15);
    public static final FieldDef D_DUMMY1 = c("ダミー(1)", 4);
    public static final FieldDef D_YOKIN_SHUMOKU = n("預金種目", 1);
    public static final FieldDef D_KOUZA = n("口座番号", 7);
    public static final FieldDef D_YOKINSHA_NAME = c("預金者名", 30);
    public static final FieldDef D_KINGAKU = n("引落金額", 10);
    public static final FieldDef D_SHINKI_CODE = n("新規コード", 1);
    public static final FieldDef D_KOKYAKU_NO = c("顧客番号", 20);
    public static final FieldDef D_RESULT = n("振替結果コード", 1);
    public static final FieldDef D_DUMMY2 = c("ダミー(2)", 8);
    static { end(); }

    // ---- トレーラレコード ----
    static { begin(RecType.TRAILER); }
    public static final FieldDef T_KUBUN = n("データ区分", 1);
    public static final FieldDef T_TOTAL_COUNT = n("合計件数", 6);
    public static final FieldDef T_TOTAL_AMOUNT = n("合計金額", 12);
    public static final FieldDef T_OK_COUNT = n("振替済件数", 6);
    public static final FieldDef T_OK_AMOUNT = n("振替済金額", 12);
    public static final FieldDef T_NG_COUNT = n("振替不能件数", 6);
    public static final FieldDef T_NG_AMOUNT = n("振替不能金額", 12);
    public static final FieldDef T_DUMMY = c("ダミー", 65);
    static { end(); }

    // ---- エンドレコード ----
    static { begin(RecType.END); }
    public static final FieldDef E_KUBUN = n("データ区分", 1);
    public static final FieldDef E_DUMMY = c("ダミー", 119);
    static { end(); }

    public static final List<FieldDef> ALL = Collections.unmodifiableList(all);

    public static List<FieldDef> fieldsOf(RecType t) {
        List<FieldDef> r = new ArrayList<>();
        for (FieldDef f : ALL) {
            if (f.rec == t) r.add(f);
        }
        return r;
    }

    /** 振替結果コードの意味。 */
    public static String resultCodeName(char c) {
        switch (c) {
            case '0': return "振替済";
            case '1': return "資金不足";
            case '2': return "預金取引なし";
            case '3': return "預金者の都合による振替停止";
            case '4': return "預金口座振替依頼書なし";
            case '8': return "委託者の都合による振替停止";
            case '9': return "その他";
            default: return "(規定外のコード)";
        }
    }

    private Layout() {
    }
}
