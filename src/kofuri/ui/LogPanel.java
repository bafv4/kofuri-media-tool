package kofuri.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import kofuri.core.SafeOutput;
import java.util.ArrayDeque;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import kofuri.core.Log;

/** ログ表示画面。どのスレッドからでも書き込める。 */
public final class LogPanel extends JPanel implements Log {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JTextPane pane = new JTextPane();
    private final JCheckBox autoScroll = new JCheckBox("自動スクロール", true);
    private final SimpleAttributeSet info = new SimpleAttributeSet();
    private final SimpleAttributeSet warn = new SimpleAttributeSet();
    private final SimpleAttributeSet error = new SimpleAttributeSet();

    public LogPanel() {
        super(new BorderLayout(0, 4));
        pane.setEditable(false);
        pane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        StyleConstants.setForeground(info, new Color(0x202020));
        StyleConstants.setForeground(warn, new Color(0x9A5B00));
        StyleConstants.setForeground(error, new Color(0xB00020));
        StyleConstants.setBold(error, true);

        JButton clear = new JButton("クリア");
        clear.addActionListener(e -> pane.setText(""));
        JButton save = new JButton("ログを保存…");
        save.addActionListener(e -> save());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.add(save);
        bar.add(clear);
        bar.add(autoScroll);
        add(bar, BorderLayout.NORTH);
        add(new JScrollPane(pane), BorderLayout.CENTER);
    }

    /** 未表示のログ行 {種別, 文字列}。 */
    private final ArrayDeque<Object[]> pending = new ArrayDeque<>();
    private boolean scheduled;

    @Override
    public synchronized void log(Level level, String message) {
        pending.add(new Object[] {level, LocalDateTime.now().format(TS) + " [" + level.label + "] " + message + "\n"});
        if (!scheduled) {
            scheduled = true;
            SwingUtilities.invokeLater(this::flush);
        }
    }

    private void flush() {
        java.util.List<Object[]> batch;
        synchronized (this) {
            batch = new java.util.ArrayList<>(pending);
            pending.clear();
            scheduled = false;
        }
        StyledDocument doc = pane.getStyledDocument();
        try {
            // 同じ種別が続く行はまとめて挿入する（色分けは種別ごと）
            int i = 0;
            while (i < batch.size()) {
                Level lv = (Level) batch.get(i)[0];
                StringBuilder run = new StringBuilder();
                while (i < batch.size() && batch.get(i)[0] == lv) run.append((String) batch.get(i++)[1]);
                doc.insertString(doc.getLength(), run.toString(),
                        lv == Level.ERROR ? error : lv == Level.WARN ? warn : info);
            }
            if (doc.getLength() > 500000) {
                int cut = doc.getLength() - 400000;
                doc.remove(0, cut + doc.getText(cut, 400000).indexOf('\n') + 1);
                doc.insertString(0, "（古いログは省略されました）\n", warn);
            }
        } catch (BadLocationException ex) {
            throw new IllegalStateException(ex);
        }
        if (autoScroll.isSelected()) pane.setCaretPosition(doc.getLength());
    }

    private void save() {
        JFileChooser fc = new JFileChooser(System.getProperty("user.dir"));
        fc.setDialogTitle("ログの保存先");
        fc.setSelectedFile(new java.io.File("kofuri-tool-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".log"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.io.File f = fc.getSelectedFile();
        if (f.exists()) {
            JOptionPane.showMessageDialog(this, "既存ファイルには保存できません。別名を指定してください。");
            return;
        }
        flush();
        String snapshot = pane.getText();
        new javax.swing.SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws IOException {
                SafeOutput.save(f.toPath(), snapshot.getBytes(StandardCharsets.UTF_8));
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    log(Level.INFO, "ログを保存しました。");
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(LogPanel.this, "ログを保存できませんでした。保存先を確認してください。",
                            "エラー", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}
