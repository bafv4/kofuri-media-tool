package kofuri;

import java.util.Collections;
import java.util.List;

import kofuri.SampleData.Consignor;
import kofuri.SampleData.Item;
import kofuri.core.CompareOptions;
import kofuri.core.CompareResult;
import kofuri.core.Encoding;
import kofuri.core.Finding;
import kofuri.core.Layout;
import kofuri.core.Log;
import kofuri.core.MediaComparator;
import kofuri.core.MediaFile;
import kofuri.core.MediaFormatException;
import kofuri.core.Rec;
import kofuri.core.ResultReflector;
import kofuri.core.ResultReflector.TrailerMode;

/** 外部ライブラリを使わない簡易テスト。失敗があれば終了コード1。 */
public final class CoreTest {

    static int pass, fail;
    static final Log NOLOG = (lv, m) -> { };

    static void check(String name, boolean ok) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("NG: " + name);
        }
    }

    static MediaFile mf(String name, List<Consignor> cs, boolean res, String nl, Encoding e) throws Exception {
        return MediaFile.parse(name, SampleData.build(cs, res, nl, e));
    }

    static void dump(CompareResult r) {
        for (Finding f : r.findings) System.out.println("   " + f.level + " " + f.toLogLine());
    }

    public static void main(String[] args) throws Exception {
        CompareOptions opt = CompareOptions.defaults();

        for (boolean multi : new boolean[] {false, true}) {
            String p = multi ? "[マルチ] " : "[シングル] ";
            List<Consignor> o = SampleData.oldSet(multi);
            List<Consignor> n = SampleData.newSet(o);

            // --- 同値確認: 自由使用欄だけ違う → 同値 ---
            CompareResult r = MediaComparator.compare(mf("o", o, false, "\r\n", Encoding.JIS),
                    mf("n", n, false, "\r\n", Encoding.JIS), opt);
            check(p + "自由使用欄のみ相違は同値", r.isEquivalent() && r.onlyOld == 0 && r.onlyNew == 0);
            check(p + "マルチ判定", mf("o", o, false, "", Encoding.JIS).isMulti() == multi);

            // --- 顧客番号を比較対象にすると差異 ---
            CompareOptions strict = opt.copy();
            strict.compared.add(Layout.D_KOKYAKU_NO);
            r = MediaComparator.compare(mf("o", o, false, "\r\n", Encoding.JIS),
                    mf("n", n, false, "\r\n", Encoding.JIS), strict);
            check(p + "顧客番号を比較すれば差異", !r.isEquivalent());

            // --- 並び順違い（データ・委託者とも）→ 同値（警告） ---
            List<Consignor> shuffled = SampleData.newSet(o);
            Collections.reverse(shuffled.get(0).items);
            Collections.reverse(shuffled);
            r = MediaComparator.compare(mf("o", o, false, "\r\n", Encoding.JIS),
                    mf("n", shuffled, false, "\r\n", Encoding.JIS), opt);
            check(p + "並び順違いは同値(警告あり)", r.isEquivalent() && r.warnings() > 0);

            // --- 物理形式違い（固定長・EBCDIC）→ 同値 ---
            r = MediaComparator.compare(mf("o", o, false, "\r\n", Encoding.JIS),
                    mf("n", n, false, "", Encoding.EBCDIC), opt);
            check(p + "固定長EBCDICでも同値", r.isEquivalent());

            // --- 金額違い・欠落 ---
            List<Consignor> bad = SampleData.newSet(o);
            Item x = bad.get(0).items.get(2);
            bad.get(0).items.set(2, new Item("0005", "ｱｵｿﾞﾗｷﾞﾝｺｳ", "210", "ﾖｺﾊﾏ", "2", "3333333", "ｻﾄｳ ｼﾞﾛｳ", 3000,
                    "0", x.name));
            bad.get(0).items.remove(3);
            r = MediaComparator.compare(mf("o", o, false, "\r\n", Encoding.JIS),
                    mf("n", bad, false, "\r\n", Encoding.JIS), opt);
            check(p + "金額違い・欠落を検出", !r.isEquivalent() && r.onlyOld == 2 && r.onlyNew == 1);

            // --- 名義違い ---
            List<Consignor> nm = SampleData.newSet(o);
            Item y = nm.get(0).items.get(0);
            nm.get(0).items.set(0, new Item(y.bank, "ﾐﾂﾊﾞｷﾞﾝｺｳ", y.branch, "ｼﾝｼﾞﾕｸ", y.type, y.account, "ﾔﾏﾀﾞ ﾀﾛ",
                    y.amount, "1", "N"));
            r = MediaComparator.compare(mf("o", o, false, "\r\n", Encoding.JIS),
                    mf("n", nm, false, "\r\n", Encoding.JIS), opt);
            check(p + "預金者名違いを検出", r.fieldDiffs == 1 && !r.isEquivalent());

            // --- 結果反映 ---
            o.get(0).items.get(1).result = '1';
            o.get(0).items.get(5).result = '1';
            if (multi) o.get(1).items.get(1).result = '9';
            for (String nl : new String[] {"\r\n", ""}) {
                for (Encoding enc : Encoding.values()) {
                    MediaFile om = mf("o", o, true, "\r\n", Encoding.JIS);
                    MediaFile nmf = mf("n", shuffled, false, nl, enc);
                    ResultReflector.Result rr = ResultReflector.reflect(om, nmf, opt, TrailerMode.RECALC, NOLOG);
                    String q = p + "反映(" + enc + (nl.isEmpty() ? ",固定長" : ",改行") + ") ";
                    check(q + "成功", rr.success());
                    if (!rr.success()) {
                        for (Finding f : rr.findings) System.out.println("   " + f.toLogLine());
                        continue;
                    }
                    MediaFile out = MediaFile.parse("out", rr.output);
                    check(q + "サイズ不変", rr.output.length == nmf.raw.length);
                    int ng = 0;
                    for (Rec d : out.records) {
                        if (d.type.code == '2' && d.get(Layout.D_RESULT).charAt(0) != '0') {
                            ng++;
                            String acct = d.get(Layout.D_KOUZA);
                            check(q + "不能口座 " + acct,
                                    acct.equals("2222222") || acct.equals("5555555") || acct.equals("7777777"));
                            check(q + "自由使用欄は新のまま", d.get(Layout.D_KOKYAKU_NO).startsWith("N-"));
                        }
                    }
                    check(q + "不能件数", ng == (multi ? 3 : 2));
                    Rec t = null;
                    for (kofuri.core.Block b : out.blocks) {
                        if (b.consignorCode().equals("0000012345")) t = b.trailer;
                    }
                    check(q + "トレーラ再集計", t.num(Layout.T_OK_COUNT) == 4 && t.num(Layout.T_NG_COUNT) == 2
                            && t.num(Layout.T_NG_AMOUNT) == 13500 && t.num(Layout.T_OK_AMOUNT) == 18600);
                    check(q + "重複キー要確認の警告", rr.count(Log.Level.WARN) > 0);
                    // 反映後は旧返却媒体と（結果コード込みで）同値
                    check(q + "反映後は旧返却と同値", MediaComparator.compare(om, out, opt).isEquivalent());
                }
            }
            // トレーラ更新なし
            MediaFile nmf = mf("n", n, false, "\r\n", Encoding.JIS);
            ResultReflector.Result rr = ResultReflector.reflect(mf("o", o, true, "\r\n", Encoding.JIS), nmf, opt,
                    TrailerMode.NONE, NOLOG);
            check(p + "トレーラ更新なし",
                    rr.success() && MediaFile.parse("x", rr.output).blocks.get(0).trailer.num(Layout.T_NG_COUNT) == 0);
            rr = ResultReflector.reflect(mf("o", o, true, "\r\n", Encoding.JIS), nmf, opt, TrailerMode.COPY, NOLOG);
            check(p + "トレーラ転記",
                    rr.success() && MediaFile.parse("x", rr.output).blocks.get(0).trailer.num(Layout.T_NG_COUNT) == 2);

            // 差異がある場合は反映中止
            rr = ResultReflector.reflect(mf("o", o, true, "\r\n", Encoding.JIS),
                    mf("n", bad, false, "\r\n", Encoding.JIS), opt, TrailerMode.RECALC, NOLOG);
            check(p + "差異ありは反映中止", !rr.success() && rr.output == null);
        }

        // --- 形式不正 ---
        byte[] ok = SampleData.build(SampleData.oldSet(true), false, "", Encoding.JIS);
        byte[] cut = java.util.Arrays.copyOf(ok, ok.length - 5);
        check("サイズ不正を検出", throwsFormat(cut));
        check("ヘッダ以外で開始を検出", throwsFormat(java.util.Arrays.copyOfRange(ok, 120, ok.length)));
        check("空ファイルを検出", throwsFormat(new byte[0]));
        byte[] eof = java.util.Arrays.copyOf(ok, ok.length + 1);
        eof[ok.length] = 0x1A;
        check("EOF(0x1A)付きを読める", !throwsFormat(eof));
        // トレーラ合計不一致
        byte[] tb = ok.clone();
        MediaFile m = MediaFile.parse("m", ok);
        tb[m.blocks.get(0).trailer.offset + 6] = '9';
        check("トレーラ合計件数不一致を検出",
                !MediaComparator.compare(MediaFile.parse("a", tb), MediaFile.parse("b", ok), opt).isEquivalent());

        System.out.println("テスト結果: OK=" + pass + " NG=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }

    static boolean throwsFormat(byte[] b) {
        try {
            MediaFile.parse("t", b);
            return false;
        } catch (MediaFormatException e) {
            return true;
        }
    }
}
