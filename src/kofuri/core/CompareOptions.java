package kofuri.core;

import java.util.LinkedHashSet;
import java.util.Set;

import kofuri.core.FieldDef.RecType;

/** 照合条件（比較対象とする項目、データレコードの照合キー項目）。 */
public final class CompareOptions {

    /** 比較対象とする項目。 */
    public final Set<FieldDef> compared = new LinkedHashSet<>();
    /** 新旧のデータレコードを対応付けるキー項目（データレコードの項目のみ）。 */
    public final Set<FieldDef> keys = new LinkedHashSet<>();
    /**
     * true: 片方の媒体にしかない委託者をエラーではなく警告として扱う（振替結果反映用。
     * 両方にある委託者だけを処理対象にする）。同値確認では false（差異として扱う）。
     */
    public boolean unmatchedBlocksAsWarning;

    /**
     * 既定値: 自由使用欄（顧客番号）とダミー欄を比較対象外とし、
     * 銀行番号・支店番号・預金種目・口座番号・引落金額で対応付ける。
     */
    public static CompareOptions defaults() {
        CompareOptions o = new CompareOptions();
        for (FieldDef f : Layout.ALL) {
            if (f.rec == RecType.END) continue;
            if (f.name.startsWith("ダミー")) continue;
            if (f == Layout.D_KOKYAKU_NO) continue;
            o.compared.add(f);
        }
        o.keys.add(Layout.D_BANK_CODE);
        o.keys.add(Layout.D_BRANCH_CODE);
        o.keys.add(Layout.D_YOKIN_SHUMOKU);
        o.keys.add(Layout.D_KOUZA);
        o.keys.add(Layout.D_KINGAKU);
        return o;
    }

    public CompareOptions copy() {
        CompareOptions o = new CompareOptions();
        o.compared.addAll(compared);
        o.keys.addAll(keys);
        o.unmatchedBlocksAsWarning = unmatchedBlocksAsWarning;
        return o;
    }

    /** 振替結果に関する項目（結果コード、トレーラの振替済／不能欄）を比較対象外にした条件を返す。 */
    public CompareOptions withoutResultFields() {
        CompareOptions o = copy();
        o.compared.remove(Layout.D_RESULT);
        o.keys.remove(Layout.D_RESULT);
        o.compared.remove(Layout.T_OK_COUNT);
        o.compared.remove(Layout.T_OK_AMOUNT);
        o.compared.remove(Layout.T_NG_COUNT);
        o.compared.remove(Layout.T_NG_AMOUNT);
        return o;
    }

    /** 反映時は GUI の選択にかかわらず口座・金額・引落日を照合する。 */
    public CompareOptions forReflection() {
        CompareOptions o = withoutResultFields();
        o.unmatchedBlocksAsWarning = true;
        o.keys.addAll(defaults().keys);
        o.compared.addAll(o.keys);
        o.compared.addAll(java.util.List.of(Layout.H_ITAKUSHA_CODE, Layout.H_HIKIOTOSHI_BI,
                Layout.H_SHUBETSU, Layout.H_BANK_CODE, Layout.H_BRANCH_CODE, Layout.H_YOKIN_SHUMOKU,
                Layout.H_KOUZA, Layout.T_TOTAL_COUNT, Layout.T_TOTAL_AMOUNT));
        return o;
    }

    public String describe() {
        StringBuilder ex = new StringBuilder();
        for (FieldDef f : Layout.ALL) {
            if (f.rec == RecType.END || compared.contains(f)) continue;
            if (ex.length() > 0) ex.append("、");
            ex.append(f);
        }
        StringBuilder k = new StringBuilder();
        for (FieldDef f : keys) {
            if (k.length() > 0) k.append("＋");
            k.append(f.name);
        }
        return "照合キー: " + k + " ／ 比較対象外: " + (ex.length() == 0 ? "なし" : ex);
    }
}
