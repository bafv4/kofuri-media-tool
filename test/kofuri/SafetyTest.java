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
        check("重複契約の誤反映防止", !accepted(mf("old", old, true, "", Encoding.JIS),
                mf("new", fresh, false, "", Encoding.JIS), opt));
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
