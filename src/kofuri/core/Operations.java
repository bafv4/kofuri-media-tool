package kofuri.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import kofuri.core.Log.Level;

/** GUI・コマンドラインの双方から呼び出す処理本体（ファイル読込～照合／反映～出力、ログ出力）。 */
public final class Operations {

    /** 処理結果。 */
    public static final class Outcome {
        public boolean reflectMode;
        public List<Finding> findings;
        public CompareResult compare;
        public ResultReflector.Result reflect;
        public Path output;
        /** 同値確認: 同値／結果反映: 出力成功。 */
        public boolean ok;
        public int errors;
        public int warnings;
        public String summary;
    }

    private Operations() {
    }

    public static Outcome compare(Path oldP, Path newP, CompareOptions opt, Log log)
            throws IOException, MediaFormatException {
        log.info("===== 同値確認 開始 =====");
        MediaFile o = load("旧媒体", oldP, log);
        MediaFile n = load("新媒体", newP, log);
        log.info(opt.describe());
        CompareResult cr = MediaComparator.compare(o, n, opt);

        Outcome out = new Outcome();
        out.compare = cr;
        out.findings = cr.findings;
        finish(out, log);
        out.ok = cr.isEquivalent();
        String cnt = "対応 " + cr.matchedRecords + " 件／旧のみ " + cr.onlyOld + " 件／新のみ " + cr.onlyNew
                + " 件／項目差異 " + cr.fieldDiffs + " 件／警告 " + out.warnings + " 件";
        out.summary = out.ok ? "同値です（比較対象項目に差異なし）　" + cnt : "差異があります（エラー " + out.errors + " 件）　" + cnt;
        log.log(out.ok ? Level.INFO : Level.ERROR, "結果: " + out.summary);
        log.info("===== 同値確認 終了 =====");
        return out;
    }

    public static Outcome reflect(Path oldP, Path newP, Path outP, CompareOptions opt,
            ResultReflector.TrailerMode mode, Log log) throws IOException, MediaFormatException {
        log.info("===== 振替結果反映 開始 =====");
        Path ao = oldP.toAbsolutePath().normalize();
        Path an = newP.toAbsolutePath().normalize();
        Path aout = outP.toAbsolutePath().normalize();
        if (aout.equals(ao) || aout.equals(an)) {
            throw new IOException("出力先に入力ファイルと同じパスは指定できません（入力媒体は上書きしません）。");
        }
        MediaFile o = load("旧媒体(返却)", oldP, log);
        MediaFile n = load("新媒体", newP, log);
        log.info(opt.withoutResultFields().describe());
        log.info("トレーラの振替済／不能欄: " + mode.label);
        ResultReflector.Result rr = ResultReflector.reflect(o, n, opt, mode, log);

        Outcome out = new Outcome();
        out.reflectMode = true;
        out.reflect = rr;
        out.compare = rr.compare;
        out.findings = rr.findings;
        finish(out, log);
        if (rr.success()) {
            Files.write(outP, rr.output);
            out.output = outP;
            out.ok = true;
            log.info("出力: " + aout + " (" + rr.output.length + " バイト, SHA-256=" + sha256(rr.output) + ")");
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Character, long[]> e : rr.stats.entrySet()) {
                String line = "結果コード " + e.getKey() + " (" + Layout.resultCodeName(e.getKey()) + "): "
                        + e.getValue()[0] + " 件 " + e.getValue()[1] + " 円";
                log.info("  " + line);
                if (sb.length() > 0) sb.append("、");
                sb.append(Layout.resultCodeName(e.getKey())).append(' ').append(e.getValue()[0]).append("件");
            }
            out.summary = "振替結果を反映しました（" + rr.reflected + " 件: " + sb + "）"
                    + (out.warnings > 0 ? "　※警告 " + out.warnings + " 件あり。内容を確認してください" : "");
            log.log(out.warnings > 0 ? Level.WARN : Level.INFO, "結果: " + out.summary);
        } else {
            out.summary = "反映を中止しました（エラー " + out.errors + " 件）。出力ファイルは作成していません";
            log.error("結果: " + out.summary);
        }
        log.info("===== 振替結果反映 終了 =====");
        return out;
    }

    private static void finish(Outcome out, Log log) {
        for (Finding f : out.findings) {
            log.log(f.level, f.toLogLine());
            if (f.level == Level.ERROR) out.errors++;
            if (f.level == Level.WARN) out.warnings++;
        }
    }

    private static MediaFile load(String label, Path p, Log log) throws IOException, MediaFormatException {
        byte[] raw = Files.readAllBytes(p);
        log.info(label + ": " + p.toAbsolutePath().normalize() + " (" + raw.length + " バイト, SHA-256="
                + sha256(raw) + ")");
        MediaFile m = MediaFile.parse(p.getFileName().toString(), raw);
        log.info("  " + m.describe());
        for (Block b : m.blocks) {
            log.info("  委託者 " + b.label() + " 引落日=" + b.header.get(Layout.H_HIKIOTOSHI_BI) + " データ "
                    + b.data.size() + " 件 合計金額=" + b.trailer.get(Layout.T_TOTAL_AMOUNT));
        }
        return m;
    }

    static String sha256(byte[] b) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "(算出不可)";
        }
    }
}
