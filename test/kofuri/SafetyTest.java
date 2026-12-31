package kofuri;

import static kofuri.CoreTest.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import kofuri.SampleData.Consignor;
import kofuri.core.*;
import kofuri.core.ResultReflector.TrailerMode;

final class SafetyTest {
    private static boolean accepted(MediaFile old, MediaFile fresh, CompareOptions opt) {
        return ResultReflector.reflect(old, fresh, opt, TrailerMode.RECALC, NOLOG).success();
    }

    static void run() throws Exception {
        CompareOptions opt = CompareOptions.defaults();
        List<Consignor> old = SampleData.oldSet(false);
        List<Consignor> fresh = SampleData.newSet(old);
        MediaFile input = mf("new", fresh, false, "", Encoding.JIS);
        check("依頼媒体を返却として使用不可", !accepted(mf("old", old, false, "", Encoding.JIS), input, opt));
        old.get(0).items.get(5).result = '1';
        Collections.swap(fresh.get(0).items, 4, 5);
        // 区別できない重複明細で結果が分かれた場合: 中止せず、該当明細だけ新媒体のままにして警告する
        ResultReflector.Result dupR = ResultReflector.reflect(mf("old", old, true, "", Encoding.JIS),
                mf("new", fresh, false, "", Encoding.JIS), opt, TrailerMode.RECALC, NOLOG);
        check("重複契約があっても続行", dupR.success() && dupR.skipped == 2 && dupR.reflected == 4);
        boolean dupWarn = false;
        for (Finding f : dupR.findings) {
            if (f.level == Log.Level.WARN && f.message.contains("要確認")) dupWarn = true;
        }
        check("重複契約は要確認の警告", dupWarn);
        if (dupR.success()) {
            List<Rec> dupOut = MediaFile.parse("out", dupR.output).blocks.get(0).data;
            MediaFile dupNew = mf("new", fresh, false, "", Encoding.JIS);
            boolean untouched = true;
            for (int i = 4; i <= 5; i++) {
                int off = dupOut.get(i).offset;
                for (int k = 0; k < Layout.RECORD_LENGTH; k++) {
                    if (dupR.output[off + k] != dupNew.raw[off + k]) untouched = false;
                }
            }
            check("重複契約: 該当明細は新媒体と1バイトも変わらない", untouched);
        }
        Consignor a = old.get(0).copy(), b = old.get(0).copy();
        a.items.clear();
        b.items.clear();
        a.items.add(old.get(0).items.get(4));
        b.items.add(old.get(0).items.get(5));
        check("同一条件の複数ブロックは停止", !accepted(mf("old", List.of(a,b), true, "", Encoding.JIS),
                mf("new", SampleData.newSet(List.of(b,a)), false, "", Encoding.JIS), opt));

        old.get(0).items.get(5).result = '0';
        old.get(0).items.get(1).result = '1';
        MediaFile returned = mf("old", old, true, "", Encoding.JIS);
        byte[] swap = input.raw.clone();
        for (int i = 200; i < 210; i++) {
            swap[i] = input.raw[i + 120];
            swap[i + 120] = input.raw[i];
        }
        CompareOptions loose = opt.copy();
        loose.keys.remove(Layout.D_KINGAKU);
        loose.compared.remove(Layout.D_KINGAKU);
        check("金額比較を解除しても誤反映不可", !accepted(returned, MediaFile.parse("new", swap), loose));
        byte[] invalid = returned.raw.clone();
        invalid[returned.blocks.get(0).trailer.offset + 54] = '9';
        for (TrailerMode mode : TrailerMode.values()) {
            check("返却集計不一致 " + mode, !ResultReflector.reflect(MediaFile.parse("old", invalid),
                    input, opt, mode, NOLOG).success());
        }
        byte[] unknown = returned.raw.clone();
        unknown[240 + 111] = '7';
        check("規定外コード", !accepted(MediaFile.parse("old", unknown), input, opt));
        check("新媒体の結果上書き防止", !accepted(returned, returned, opt));
        // 種別コードが 91 以外（ゆうちょ銀行の 30 など）でも、新旧で一致していれば反映できる
        byte[] old30 = returned.raw.clone();
        byte[] new30 = input.raw.clone();
        old30[1] = '3'; old30[2] = '0';
        new30[1] = '3'; new30[2] = '0';
        check("種別コード30でも反映できる", accepted(MediaFile.parse("old", old30), MediaFile.parse("new", new30), opt));
        check("種別コードが新旧で違えば中止", !accepted(MediaFile.parse("old", old30), input, opt));

        // ゆうちょ銀行（取引銀行番号 9900）: ヘッダの口座番号(委託者)が違っても差異にせず情報にする
        int hb = Layout.H_BANK_CODE.offset;
        int hk = Layout.H_KOUZA.offset;
        byte[] yOld = returned.raw.clone();
        byte[] yNew = input.raw.clone();
        byte[] otherNew = input.raw.clone();
        for (int i = 0; i < 4; i++) {
            yOld[hb + i] = (byte) "9900".charAt(i);
            yNew[hb + i] = (byte) "9900".charAt(i);
        }
        for (int i = 0; i < 7; i++) {
            yNew[hk + i] = '0';
            otherNew[hk + i] = '0';
        }
        CompareResult yc = MediaComparator.compare(MediaFile.parse("old", yOld), MediaFile.parse("new", yNew),
                opt.withoutResultFields());
        boolean yInfo = false;
        for (Finding f : yc.findings) {
            if (f.level == Log.Level.INFO && f.field.equals(Layout.H_KOUZA.name)) yInfo = true;
        }
        check("ゆうちょ: ヘッダ口座番号の相違は情報", yc.isEquivalent() && yInfo);
        check("ゆうちょ: ヘッダ口座番号が違っても反映できる",
                accepted(MediaFile.parse("old", yOld), MediaFile.parse("new", yNew), opt));
        check("ゆうちょ以外: ヘッダ口座番号の相違は差異", !MediaComparator.compare(returned,
                MediaFile.parse("new", otherNew), opt.withoutResultFields()).isEquivalent());
        check("ゆうちょ以外: ヘッダ口座番号が違えば反映中止", !accepted(returned, MediaFile.parse("new", otherNew), opt));

        // 片方の媒体にしかない委託者: 反映では警告にとどめ、両方にある委託者だけ反映する
        List<Consignor> two = SampleData.oldSet(true);
        two.get(0).items.get(1).result = '1';
        two.get(1).items.get(1).result = '9';
        List<Consignor> twoNew = SampleData.newSet(two);
        MediaFile retAB = mf("old", two, true, "", Encoding.JIS);
        MediaFile retA = mf("old", two.subList(0, 1), true, "", Encoding.JIS);
        MediaFile newAB = mf("new", twoNew, false, "", Encoding.JIS);
        MediaFile newA = mf("new", twoNew.subList(0, 1), false, "", Encoding.JIS);
        MediaFile newB = mf("new", twoNew.subList(1, 2), false, "", Encoding.JIS);
        ResultReflector.Result part = ResultReflector.reflect(retAB, newA, opt, TrailerMode.RECALC, NOLOG);
        check("旧のみの委託者は警告で続行", part.success() && part.compare.onlyOldBlocks == 1
                && part.count(Log.Level.WARN) > 0 && part.reflected == 6);
        part = ResultReflector.reflect(retA, newAB, opt, TrailerMode.RECALC, NOLOG);
        check("新のみの委託者は警告で続行", part.success() && part.compare.onlyNewBlocks == 1 && part.reflected == 6);
        if (part.success()) {
            Block nbk = newAB.blocks.get(1);
            boolean same = true;
            for (int i = nbk.header.offset; i < nbk.trailer.offset + Layout.RECORD_LENGTH; i++) {
                if (part.output[i] != newAB.raw[i]) same = false;
            }
            check("新のみの委託者は1バイトも変わらない", same);
            check("両方にある委託者は反映される", MediaFile.parse("o", part.output).blocks.get(0).data.get(1)
                    .get(Layout.D_RESULT).equals("1"));
        }
        check("共通の委託者がなければ中止", !ResultReflector.reflect(retA, newB, opt, TrailerMode.RECALC, NOLOG).success());
        check("同値確認では片方のみの委託者は差異", !MediaComparator.compare(retAB, newA, opt.withoutResultFields())
                .isEquivalent());

        // 検出事項が大量でも中止せず、全件数で判定し、どの項目が違うかが分かる
        List<Consignor> many = SampleData.oldSet(false);
        Consignor mc = many.get(0);
        mc.items.clear();
        for (int i = 0; i < 12000; i++) {
            mc.items.add(new SampleData.Item("0001", "ﾐﾂﾊﾞｷﾞﾝｺｳ", "101", "ｼﾝｼﾞﾕｸ", "1", String.format("%07d", i),
                    "ﾔﾏﾀﾞ ﾀﾛｳ", 1000, "0", "K" + i));
        }
        byte[] manyOld = SampleData.build(many, false, "", Encoding.JIS);
        byte[] manyNew = SampleData.build(SampleData.newSet(many), false, "", Encoding.JIS);
        for (Rec r : MediaFile.parse("n", manyNew).records) {
            if (r.type.code == '2') manyNew[r.offset + Layout.D_SHINKI_CODE.offset] = '1';
        }
        CompareResult big = MediaComparator.compare(MediaFile.parse("o", manyOld), MediaFile.parse("n", manyNew), opt);
        check("大量差異: 全件数で判定", !big.isEquivalent() && big.errors() == 12000 && big.fieldDiffs == 12000);
        check("大量差異: 保持件数は上限まで", big.findings.size() <= 3 * FindingList.KEEP_PER_LEVEL
                && big.findings.omitted() == 12000 - FindingList.KEEP_PER_LEVEL);
        check("大量差異: 項目別件数", Integer.valueOf(12000).equals(big.fieldDiffCounts.get("データ.新規コード")));
        check("大量差異: 反映は中止", !ResultReflector.reflect(MediaFile.parse("o", manyOld),
                MediaFile.parse("n", manyNew), opt, TrailerMode.NONE, NOLOG).success());

        Path dir = Files.createTempDirectory("kofuri-test");
        Path src = dir.resolve("secret-old"), dst = dir.resolve("secret-new"), out = dir.resolve("secret-out");
        try {
            Files.write(src, returned.raw);
            Files.write(dst, input.raw);
            StringBuilder log = new StringBuilder();
            Log capture = (lv, line) -> log.append(line);
            check("正常保存", Operations.reflect(src, dst, out, opt, TrailerMode.RECALC, capture).ok);
            byte[] saved = Files.readAllBytes(out);
            try {
                SafeOutput.save(out, new byte[] {0});
                check("既存ファイル書換禁止", false);
            } catch (java.nio.file.FileAlreadyExistsException expected) {
                check("既存ファイル保持", Arrays.equals(saved, Files.readAllBytes(out)));
            }
            Files.write(dst, swap);
            check("金額差異", !Operations.compare(src, dst, opt, capture).ok);
            for (String sensitive : List.of("secret-", "1111111", "ﾔﾏﾀﾞ", "0000012345", "0000005000", "12000")) {
                check("ログの機微情報除外 " + sensitive, log.indexOf(sensitive) < 0);
            }
            // ログには定型の説明と項目名が残り、何が起きたか分かる
            for (String expected : List.of("値が異なります", "引落金額", "項目別の差異件数", "旧媒体にのみ存在するデータです")) {
                check("ログに説明が残る " + expected, log.indexOf(expected) >= 0);
            }
            try (var files = Files.list(dir)) {
                check("一時ファイル削除", files.count() == 3);
            }
        } finally {
            Files.deleteIfExists(out);
            Files.deleteIfExists(dst);
            Files.deleteIfExists(src);
            Files.deleteIfExists(dir);
        }
    }
}
