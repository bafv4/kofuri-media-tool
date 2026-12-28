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
        public FindingList findings;
        /** 一覧に表示しきれず省略した検出事項の件数。 */
        public int omitted;
        public CompareResult compare;
        public ResultReflector.Result reflect;
        public Path output;
        /** 同値確認: 同値／結果反映: 出力成功。 */
        public boolean ok;
        public int errors;
        public int warnings;
        public String summary;
    }

    /** 利用者にそのまま表示できる、入力値を含まない上限エラー。 */
    public static final class LimitException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        LimitException(String message) {
            super(message);
        }
    }

    private Operations() {
    }

    // 新旧バイト列、復号文字列、索引、出力領域に対する保守的な目安。
    private static void checkInputs(Path oldP, Path newP) throws IOException {
        if (!Files.isRegularFile(oldP) || !Files.isRegularFile(newP) || Files.isSameFile(oldP, newP)) {
            throw new IOException("異なる2つの通常ファイルを指定してください。");
        }
        long budget = Math.min(Runtime.getRuntime().maxMemory() / 10, Integer.MAX_VALUE - 8L);
        if (Files.size(oldP) > budget - Files.size(newP)) {
            throw new LimitException("媒体サイズが処理上限を超えています。Java の最大ヒープ（-Xmx）を確認してください。");
        }
    }

    public static Outcome compare(Path oldP, Path newP, CompareOptions opt, Log log)
            throws IOException, MediaFormatException {
        log.info("===== 同値確認 開始 =====");
        checkInputs(oldP, newP);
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
        out.summary = (out.ok ? "同値です（比較対象項目に差異なし）　" + cnt : "差異があります（エラー " + out.errors + " 件）　" + cnt)
                + omittedNote(out);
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
        checkInputs(oldP, newP);
        MediaFile o = load("旧媒体(返却)", oldP, log);
        MediaFile n = load("新媒体", newP, log);
        log.info(opt.forReflection().describe());
        log.info("トレーラの振替済／不能欄: " + mode.label);
        ResultReflector.Result rr = ResultReflector.reflect(o, n, opt, mode, log);

        Outcome out = new Outcome();
        out.reflectMode = true;
        out.reflect = rr;
        out.compare = rr.compare;
        out.findings = rr.findings;
        finish(out, log);
        if (rr.success()) {
            SafeOutput.save(outP, rr.output);
            out.output = outP;
            out.ok = true;
            log.info("出力 (" + rr.output.length + " バイト, SHA-256=" + sha256(rr.output) + ")");
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Character, long[]> e : rr.stats.entrySet()) {
                String line = "結果コード " + e.getKey() + " (" + Layout.resultCodeName(e.getKey()) + "): "
                        + e.getValue()[0] + " 件";
                log.info("  " + line);
                if (sb.length() > 0) sb.append("、");
                sb.append(Layout.resultCodeName(e.getKey())).append(' ').append(e.getValue()[0]).append("件");
            }
            if (rr.skipped > 0) {
                log.warn("未反映（新媒体のまま変更なし）: " + rr.skipped + " 件。該当明細は警告を確認し、別途対応してください。");
            }
            int ob = rr.compare.onlyOldBlocks;
            int nb = rr.compare.onlyNewBlocks;
            if (ob + nb > 0) {
                log.warn("片方の媒体にしかない委託者: 旧のみ " + ob + " 件（結果の反映先なし）／新のみ " + nb
                        + " 件（未反映・新媒体のまま）。両方にある委託者だけを反映しました。");
            }
            out.summary = "振替結果を反映しました（" + rr.reflected + " 件: " + sb + "）"
                    + (rr.skipped > 0 ? "　【未反映 " + rr.skipped + " 件あり】" : "")
                    + (ob + nb > 0 ? "　【片方のみの委託者: 旧 " + ob + "・新 " + nb + "】" : "")
                    + (out.warnings > 0 ? "　※警告 " + out.warnings + " 件あり。内容を確認してください" : "");
            log.log(out.warnings > 0 ? Level.WARN : Level.INFO, "結果: " + out.summary);
        } else {
            out.summary = "反映を中止しました（エラー " + out.errors + " 件）。出力ファイルは作成していません" + omittedNote(out);
            log.error("結果: " + out.summary);
        }
        log.info("===== 振替結果反映 終了 =====");
        return out;
    }

    private static void finish(Outcome out, Log log) {
        int logged = 0;
        for (Finding f : out.findings) {
            if (++logged <= 500) log.log(f.level, f.toLogLine());
            else if (logged == 501) log.warn("検出事項のログは先頭500件までです。");
        }
        // 件数は、一覧に保持していない分も含めた全件数
        out.errors = out.findings.total(Level.ERROR);
        out.warnings = out.findings.total(Level.WARN);
        out.omitted = out.findings.omitted();
        if (out.compare != null && !out.compare.fieldDiffCounts.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : out.compare.fieldDiffCounts.entrySet()) {
                if (sb.length() > 0) sb.append("、");
                sb.append(e.getKey()).append(' ').append(e.getValue()).append(" 件");
            }
            log.info("項目別の差異件数: " + sb);
            if (out.omitted > 0) {
                out.findings.add(Finding.general(Level.INFO, "旧⇔新", "", "項目別の差異件数: " + sb));
            }
        }
        if (out.omitted > 0) {
            log.warn("検出事項が多いため、結果一覧は種別ごとに先頭 " + FindingList.KEEP_PER_LEVEL + " 件までです（他 "
                    + out.omitted + " 件は省略。件数と判定は全件で行っています）。");
        }
    }

    private static String omittedNote(Outcome out) {
        return out.omitted > 0 ? "　※一覧は種別ごとに先頭 " + FindingList.KEEP_PER_LEVEL + " 件まで（他 " + out.omitted
                + " 件省略）" : "";
    }

    private static MediaFile load(String label, Path p, Log log) throws IOException, MediaFormatException {
        byte[] raw = Files.readAllBytes(p);
        log.info(label + " (" + raw.length + " バイト, SHA-256="
                + sha256(raw) + ")");
        MediaFile m = MediaFile.parse(label, raw);
        log.info("  " + m.encoding.label + " / ブロック数 " + m.blocks.size() + " / レコード数 " + m.records.size());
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
