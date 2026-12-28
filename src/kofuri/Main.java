package kofuri;

import java.nio.file.Path;
import java.nio.file.Paths;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import kofuri.core.CompareOptions;
import kofuri.core.Log;
import kofuri.core.Operations;
import kofuri.core.ResultReflector.TrailerMode;
import kofuri.ui.MainFrame;

/**
 * 口座振替媒体（全銀フォーマット）新旧照合・結果反映ツール。
 *
 * <pre>
 * GUI:   java -jar kofuri-media-tool.jar [旧媒体 [新媒体 [出力先]]]
 * CLI:   java -jar kofuri-media-tool.jar --compare 旧媒体 新媒体
 *        java -jar kofuri-media-tool.jar --reflect 旧媒体(返却) 新媒体 出力先 [recalc|copy|none]
 *        終了コード 0:同値/反映成功 1:差異あり/反映中止 2:実行エラー
 * </pre>
 */
public final class Main {

    public static void main(String[] args) {
        if (args.length > 0 && args[0].startsWith("--")) {
            System.exit(cli(args));
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignore) {
                // 既定のルック＆フィールで続行
            }
            MainFrame f = new MainFrame();
            f.setPaths(args.length > 0 ? args[0] : null, args.length > 1 ? args[1] : null,
                    args.length > 2 ? args[2] : null);
            f.setVisible(true);
        });
    }

    private static int cli(String[] a) {
        Log log = (lv, m) -> System.out.println("[" + lv.label + "] " + m);
        try {
            CompareOptions opt = CompareOptions.defaults();
            Operations.Outcome o;
            if (a[0].equals("--compare") && a.length == 3) {
                o = Operations.compare(Paths.get(a[1]), Paths.get(a[2]), opt, log);
            } else if (a[0].equals("--reflect") && (a.length == 4 || a.length == 5)) {
                TrailerMode mode = a.length == 5 ? TrailerMode.valueOf(a[4].toUpperCase()) : TrailerMode.RECALC;
                Path out = Paths.get(a[3]);
                if (java.nio.file.Files.exists(out)) {
                    System.err.println("出力先が既に存在します。別名を指定してください。");
                    return 2;
                }
                o = Operations.reflect(Paths.get(a[1]), Paths.get(a[2]), out, opt, mode, log);
            } else {
                System.err.println("使い方: --compare 旧媒体 新媒体 | --reflect 旧媒体(返却) 新媒体 出力先 [recalc|copy|none]");
                return 2;
            }
            return o.ok ? 0 : 1;
        } catch (Operations.LimitException | kofuri.core.MediaFormatException e) {
            // これらのメッセージは定型文とレコード番号だけで、パスや明細の値を含まない
            System.err.println("エラー: " + e.getMessage());
            return 2;
        } catch (Exception e) {
            System.err.println("実行エラー (" + e.getClass().getSimpleName() + ")。入力形式、サイズ、保存先を確認してください。");
            return 2;
        }
    }

    private Main() {
    }
}
