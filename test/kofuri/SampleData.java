package kofuri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import kofuri.core.Encoding;

/** テスト・動作確認用の全銀フォーマット媒体を組み立てる。 */
public final class SampleData {

    /** データ1件。 */
    public static final class Item {
        final String bank, bankName, branch, branchName, type, account, name;
        final long amount;
        final String shinki;
        String free;
        char result = '0';

        Item(String bank, String bankName, String branch, String branchName, String type, String account,
                String name, long amount, String shinki, String free) {
            this.bank = bank;
            this.bankName = bankName;
            this.branch = branch;
            this.branchName = branchName;
            this.type = type;
            this.account = account;
            this.name = name;
            this.amount = amount;
            this.shinki = shinki;
            this.free = free;
        }

        Item copy() {
            Item i = new Item(bank, bankName, branch, branchName, type, account, name, amount, shinki, free);
            i.result = result;
            return i;
        }
    }

    /** 委託者1件分。 */
    public static final class Consignor {
        final String code, name, mmdd;
        final List<Item> items = new ArrayList<>();

        Consignor(String code, String name, String mmdd) {
            this.code = code;
            this.name = name;
            this.mmdd = mmdd;
        }

        Consignor copy() {
            Consignor c = new Consignor(code, name, mmdd);
            for (Item i : items) c.items.add(i.copy());
            return c;
        }
    }

    static String c(String s, int len) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < len) sb.append(' ');
        return sb.substring(0, len);
    }

    static String n(long v, int len) {
        String s = Long.toString(v);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < len; i++) sb.append('0');
        return sb.append(s).toString();
    }

    /**
     * @param withResult true: 返却媒体（トレーラに振替済／不能を設定） false: 依頼媒体
     * @param newline    レコード区切り（"" なら固定長）
     */
    public static byte[] build(List<Consignor> cs, boolean withResult, String newline, Encoding enc)
            throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] nl = newline.getBytes("US-ASCII");
        for (Consignor co : cs) {
            String h = "1" + "91" + (enc == Encoding.JIS ? "0" : "1") + co.code + c(co.name, 40) + co.mmdd + "0001"
                    + c("ﾐﾂﾊﾞｷﾞﾝｺｳ", 15) + "100" + c("ﾎﾝﾃﾝ", 15) + "1" + "1234567" + c("", 17);
            bo.write(enc.encode(h));
            bo.write(nl);
            long total = 0, okC = 0, okA = 0, ngC = 0, ngA = 0;
            for (Item it : co.items) {
                String d = "2" + it.bank + c(it.bankName, 15) + it.branch + c(it.branchName, 15) + c("", 4) + it.type
                        + it.account + c(it.name, 30) + n(it.amount, 10) + it.shinki + c(it.free, 20)
                        + (withResult ? it.result : '0') + c("", 8);
                bo.write(enc.encode(d));
                bo.write(nl);
                total += it.amount;
                if (it.result == '0') {
                    okC++;
                    okA += it.amount;
                } else {
                    ngC++;
                    ngA += it.amount;
                }
            }
            String t = "8" + n(co.items.size(), 6) + n(total, 12)
                    + (withResult ? n(okC, 6) + n(okA, 12) + n(ngC, 6) + n(ngA, 12) : n(0, 36)) + c("", 65);
            bo.write(enc.encode(t));
            bo.write(nl);
        }
        bo.write(enc.encode("9" + c("", 119)));
        bo.write(nl);
        return bo.toByteArray();
    }

    /** 旧システムの媒体（自由使用欄は旧仕様: "K" + 会員番号）。 */
    public static List<Consignor> oldSet(boolean multi) {
        List<Consignor> l = new ArrayList<>();
        Consignor a = new Consignor("0000012345", "ｶ)ｻﾝﾌﾟﾙｼﾖｳｼﾞ", "0127");
        a.items.add(new Item("0001", "ﾐﾂﾊﾞｷﾞﾝｺｳ", "101", "ｼﾝｼﾞﾕｸ", "1", "1111111", "ﾔﾏﾀﾞ ﾀﾛｳ", 5000, "1", "K0000001"));
        a.items.add(new Item("0001", "ﾐﾂﾊﾞｷﾞﾝｺｳ", "102", "ｼﾌﾞﾔ", "1", "2222222", "ｽｽﾞｷ ﾊﾅｺ", 12000, "0", "K0000002"));
        a.items.add(new Item("0005", "ｱｵｿﾞﾗｷﾞﾝｺｳ", "210", "ﾖｺﾊﾏ", "2", "3333333", "ｻﾄｳ ｼﾞﾛｳ", 3300, "0", "K0000003"));
        a.items.add(new Item("0009", "ｻｸﾗｼﾝｷﾝ", "001", "ﾎﾝﾃﾝ", "1", "4444444", "ﾀﾅｶ ｻﾌﾞﾛｳ", 8800, "0", "K0000004"));
        // 同一口座・同一金額が2件（契約違い。自由使用欄でのみ区別できる）
        a.items.add(new Item("0009", "ｻｸﾗｼﾝｷﾝ", "001", "ﾎﾝﾃﾝ", "1", "5555555", "ｲﾄｳ ｼﾛｳ", 1500, "0", "K0000005"));
        a.items.add(new Item("0009", "ｻｸﾗｼﾝｷﾝ", "001", "ﾎﾝﾃﾝ", "1", "5555555", "ｲﾄｳ ｼﾛｳ", 1500, "0", "K0000006"));
        l.add(a);
        if (multi) {
            Consignor b = new Consignor("0000067890", "ｶ)ｻﾝﾌﾟﾙｻｰﾋﾞｽ", "0127");
            b.items.add(new Item("0001", "ﾐﾂﾊﾞｷﾞﾝｺｳ", "103", "ｲｹﾌﾞｸﾛ", "1", "6666666", "ﾜﾀﾅﾍﾞ ｺﾞﾛｳ", 2200, "0", "K0000101"));
            b.items.add(new Item("0005", "ｱｵｿﾞﾗｷﾞﾝｺｳ", "211", "ｶﾜｻｷ", "1", "7777777", "ﾅｶﾑﾗ ﾕｷ", 45000, "2", "K0000102"));
            b.items.add(new Item("0005", "ｱｵｿﾞﾗｷﾞﾝｺｳ", "211", "ｶﾜｻｷ", "1", "8888888", "ｺﾊﾞﾔｼ ｹﾝ", 990, "0", "K0000103"));
            l.add(b);
        }
        return l;
    }

    /** 新システムの媒体（同一対象。自由使用欄だけ新仕様: "N-" + 契約ID + 枝番）。 */
    public static List<Consignor> newSet(List<Consignor> old) {
        List<Consignor> l = new ArrayList<>();
        for (Consignor co : old) {
            Consignor c = co.copy();
            for (Item it : c.items) {
                it.free = "N-" + it.free.substring(1) + "-01";
                it.result = '0';
            }
            l.add(c);
        }
        return l;
    }

    /** 動作確認用サンプルを出力する。 */
    public static void main(String[] args) throws IOException {
        Path dir = Paths.get(args.length > 0 ? args[0] : "samples");
        Files.createDirectories(dir);
        for (boolean multi : new boolean[] {false, true}) {
            String p = multi ? "multi" : "single";
            List<Consignor> o = oldSet(multi);
            List<Consignor> nw = newSet(o);
            Files.write(dir.resolve(p + "_1_旧_依頼.txt"), build(o, false, "\r\n", Encoding.JIS));
            Files.write(dir.resolve(p + "_2_新_依頼.txt"), build(nw, false, "\r\n", Encoding.JIS));
            // 返却: 資金不足・その他を混ぜる
            o.get(0).items.get(1).result = '1';
            // 重複キーの2件は同じ結果にする（異なる場合は反映中止）。
            o.get(0).items.get(4).result = '1';
            o.get(0).items.get(5).result = '1';
            if (multi) o.get(1).items.get(1).result = '9';
            Files.write(dir.resolve(p + "_3_旧_返却(結果入り).txt"), build(o, true, "\r\n", Encoding.JIS));
            // 差異あり: 金額違い・1件欠落
            List<Consignor> ng = newSet(oldSet(multi));
            Item x = ng.get(0).items.get(2);
            ng.get(0).items.set(2, new Item(x.bank, x.bankName, x.branch, x.branchName, x.type, x.account, x.name,
                    3000, x.shinki, x.free));
            ng.get(0).items.remove(3);
            Files.write(dir.resolve(p + "_4_新_依頼(差異あり).txt"), build(ng, false, "\r\n", Encoding.JIS));
        }
        System.out.println("サンプルを出力しました: " + dir.toAbsolutePath());
    }
}
