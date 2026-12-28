package kofuri.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.TransferHandler;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import kofuri.core.Finding;
import kofuri.core.Log;
import kofuri.core.CompareOptions;
import kofuri.core.Operations;
import kofuri.core.ResultReflector.TrailerMode;

/** メイン画面。 */
public final class MainFrame extends JFrame {
    private static final long serialVersionUID = 1L;

    private static final Color OK_BG = new Color(0xDFF3E3);
    private static final Color WARN_BG = new Color(0xFFF1CC);
    private static final Color NG_BG = new Color(0xFBD9DC);

    private final JPanel form = new JPanel(new GridBagLayout());
    private final JTextField oldField = new JTextField();
    private final JTextField newField = new JTextField();
    private final JTextField outField = new JTextField();
    private final JComboBox<TrailerMode> trailerMode = new JComboBox<>(TrailerMode.values());
    private final JButton compareBtn = new JButton("同値確認");
    private final JButton reflectBtn = new JButton("振替結果を反映して出力");
    private final JLabel banner = new JLabel("旧媒体と新媒体を指定して「同値確認」または「振替結果を反映して出力」を押してください。");
    private final JLabel status = new JLabel(" ");
    private final FindingModel findingModel = new FindingModel();
    private final LogPanel logPanel = new LogPanel();
    private final SettingsPanel settings = new SettingsPanel();
    private final JTabbedPane tabs = new JTabbedPane();
    private String lastSuggested = "";
    /** 「参照…」の初期表示フォルダ。起動時はカレントディレクトリ、以降は最後に選んだフォルダ。 */
    private File lastDir = new File(System.getProperty("user.dir"));

    public MainFrame() {
        super("口座振替媒体 新旧照合・結果反映ツール（全銀フォーマット）");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        // ---- 入力部 ----
        form.setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));
        addFileRow(form, 0, "旧媒体（旧システム出力／返却媒体）:", oldField, false);
        addFileRow(form, 1, "新媒体（新システム出力）:", newField, false);
        addFileRow(form, 2, "出力先（結果反映後の新媒体）:", outField, true);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(compareBtn);
        actions.add(reflectBtn);
        actions.add(new JLabel("　トレーラの振替済／不能欄:"));
        actions.add(trailerMode);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 1;
        g.gridy = 3;
        g.gridwidth = 2;
        g.anchor = GridBagConstraints.WEST;
        g.insets = new Insets(8, 0, 0, 0);
        form.add(actions, g);

        compareBtn.setToolTipText("旧媒体と新媒体が（自由使用欄など比較対象外の項目を除いて）同じ内容か確認します。ファイルは変更しません。");
        reflectBtn.setToolTipText("旧媒体(返却)の振替結果コードを新媒体の同じ明細へ転記し、出力先に保存します。入力ファイルは変更しません。");
        compareBtn.addActionListener(e -> run(false));
        reflectBtn.addActionListener(e -> run(true));

        // ---- 結果タブ ----
        banner.setOpaque(true);
        banner.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        banner.setFont(banner.getFont().deriveFont(Font.BOLD));
        JTable table = new JTable(findingModel);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.setRowHeight(table.getRowHeight() + 4);
        int[] widths = {60, 60, 100, 70, 50, 50, 120, 190, 190, 600};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.setDefaultRenderer(Object.class, new FindingRenderer());
        table.getTableHeader().setReorderingAllowed(false);
        JPanel resultTab = new JPanel(new BorderLayout());
        resultTab.add(banner, BorderLayout.NORTH);
        resultTab.add(new JScrollPane(table, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED), BorderLayout.CENTER);

        tabs.addTab("結果（差異・警告一覧）", resultTab);
        tabs.addTab("ログ", logPanel);
        tabs.addTab("比較設定", settings);

        status.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        getContentPane().add(form, BorderLayout.NORTH);
        getContentPane().add(tabs, BorderLayout.CENTER);
        getContentPane().add(status, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(1180, 720));
        pack();
        setLocationRelativeTo(null);
        logPanel.info("起動しました。Java " + System.getProperty("java.version"));
    }

    public void setPaths(String oldP, String newP, String outP) {
        if (oldP != null) oldField.setText(oldP);
        if (newP != null) {
            newField.setText(newP);
            suggestOutput();
        }
        if (outP != null) outField.setText(outP);
    }

    private void addFileRow(JPanel form, int row, String label, JTextField field, boolean save) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = row;
        g.insets = new Insets(3, 0, 3, 8);
        g.anchor = GridBagConstraints.EAST;
        form.add(new JLabel(label), g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, g);
        JButton browse = new JButton("参照…");
        g.gridx = 2;
        g.weightx = 0;
        g.fill = GridBagConstraints.NONE;
        g.insets = new Insets(3, 0, 3, 0);
        form.add(browse, g);
        browse.addActionListener(e -> browse(field, save));
        field.setToolTipText("ファイルをここへドラッグ＆ドロップしても指定できます。");
        installFileDrop(field);
    }

    private void browse(JTextField field, boolean save) {
        JFileChooser fc = new JFileChooser(lastDir);
        String cur = field.getText().trim();
        if (!cur.isEmpty()) fc.setSelectedFile(new File(cur));
        int r = save ? fc.showSaveDialog(this) : fc.showOpenDialog(this);
        if (r != JFileChooser.APPROVE_OPTION) return;
        lastDir = fc.getCurrentDirectory();
        field.setText(fc.getSelectedFile().getAbsolutePath());
        if (field == newField) suggestOutput();
    }

    /**
     * 新媒体の指定時、出力先が未入力か、前回の自動提案のままなら「元の名前_結果反映」を提案する
     * （新媒体を選び直したのに、前の媒体用の出力先が残るのを防ぐ）。利用者が書き換えた出力先は変更しない。
     */
    private void suggestOutput() {
        String n = newField.getText().trim();
        String cur = outField.getText().trim();
        if (n.isEmpty() || !(cur.isEmpty() || cur.equals(lastSuggested))) return;
        File f = new File(n);
        String name = f.getName();
        int dot = name.lastIndexOf('.');
        String out = dot > 0 ? name.substring(0, dot) + "_結果反映" + name.substring(dot) : name + "_結果反映";
        lastSuggested = new File(f.getAbsoluteFile().getParentFile(), out).getPath();
        outField.setText(lastSuggested);
    }

    private void installFileDrop(JTextField field) {
        TransferHandler orig = field.getTransferHandler();
        field.setTransferHandler(new TransferHandler() {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean canImport(TransferSupport s) {
                if (!field.isEnabled()) return false;
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || orig.canImport(s);
            }

            @Override
            public boolean importData(TransferSupport s) {
                if (!field.isEnabled()) return false;
                if (!s.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return orig.importData(s);
                try {
                    List<?> files = (List<?>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (files.isEmpty()) return false;
                    field.setText(((File) files.get(0)).getAbsolutePath());
                    if (field == newField) suggestOutput();
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }

            @Override
            public void exportToClipboard(JComponent c, Clipboard clip, int action) {
                orig.exportToClipboard(c, clip, action);
            }

            @Override
            public int getSourceActions(JComponent c) {
                return orig.getSourceActions(c);
            }
        });
    }

    private Path requireInput(JTextField f, String label) {
        String s = f.getText().trim();
        if (s.isEmpty()) throw new IllegalStateException(label + "を指定してください。");
        Path p = Paths.get(s);
        if (!Files.isRegularFile(p)) throw new IllegalStateException(label + "が見つかりません: " + s);
        return p;
    }

    private void run(boolean reflect) {
        final Path oldP, newP, outP;
        final CompareOptions opt;
        try {
            oldP = requireInput(oldField, "旧媒体");
            newP = requireInput(newField, "新媒体");
            if (Files.isSameFile(oldP, newP)) {
                throw new IllegalStateException("旧媒体と新媒体に同じファイルが指定されています。");
            }
            opt = settings.toOptions();
            if (reflect) {
                String s = outField.getText().trim();
                if (s.isEmpty()) throw new IllegalStateException("出力先を指定してください。");
                outP = Paths.get(s);
                if (Files.exists(outP)) {
                    throw new IllegalStateException("出力先が既に存在します。別名を指定してください。");
                }
            } else {
                outP = null;
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "入力エラー", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final TrailerMode mode = (TrailerMode) trailerMode.getSelectedItem();

        setBusy(true, reflect ? "振替結果を反映しています…" : "同値確認を実行しています…");
        new SwingWorker<Operations.Outcome, Void>() {
            @Override
            protected Operations.Outcome doInBackground() throws Exception {
                return reflect ? Operations.reflect(oldP, newP, outP, opt, mode, logPanel)
                        : Operations.compare(oldP, newP, opt, logPanel);
            }

            @Override
            protected void done() {
                try {
                    show(get());
                } catch (Exception ex) {
                    Throwable c = ex.getCause() != null ? ex.getCause() : ex;
                    String msg = c.getMessage() != null ? c.getMessage() : c.toString();
                    // 形式エラー・上限エラーの文言はパスや明細の値を含まないのでログに残す
                    boolean safe = c instanceof kofuri.core.MediaFormatException
                            || c instanceof Operations.LimitException;
                    logPanel.error("処理を中断しました" + (safe ? ": " + msg : " (" + c.getClass().getSimpleName() + ")"));
                    findingModel.set(new ArrayList<>());
                    setBanner("処理を中断しました: " + msg, NG_BG);
                    status.setText("エラー");
                    JOptionPane.showMessageDialog(MainFrame.this, msg, "エラー", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false, null);
                }
            }
        }.execute();
    }

    private void show(Operations.Outcome o) {
        List<Finding> list = new ArrayList<>(o.findings);
        // エラー → 警告 → 情報の順に表示
        list.sort((a, b) -> b.level.ordinal() - a.level.ordinal());
        findingModel.set(list);
        setBanner(o.summary, !o.ok ? NG_BG : o.warnings > 0 ? WARN_BG : OK_BG);
        status.setText((o.reflectMode ? "振替結果反映" : "同値確認") + " 完了 — エラー " + o.errors + " 件／警告 " + o.warnings
                + " 件" + (o.output != null ? " — 出力: " + o.output.toAbsolutePath() : ""));
        tabs.setSelectedIndex(0);
    }

    private void setBanner(String text, Color bg) {
        banner.setText(text);
        banner.setBackground(bg);
    }

    private void setBusy(boolean busy, String msg) {
        setDefaultCloseOperation(busy ? DO_NOTHING_ON_CLOSE : EXIT_ON_CLOSE);
        for (java.awt.Component c : form.getComponents()) c.setEnabled(!busy);
        trailerMode.setEnabled(!busy);
        tabs.setEnabledAt(2, !busy);
        if (busy) tabs.setSelectedIndex(0);
        compareBtn.setEnabled(!busy);
        reflectBtn.setEnabled(!busy);
        setCursor(busy ? Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR) : Cursor.getDefaultCursor());
        if (msg != null) status.setText(msg);
    }

    // ---- 差異一覧テーブル ----
    private static final class FindingModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] cols = {"種別", "対象", "委託者コード", "レコード", "旧#", "新#", "項目", "旧の値", "新の値", "内容"};
        private List<Finding> rows = new ArrayList<>();

        void set(List<Finding> l) {
            rows = l;
            fireTableDataChanged();
        }

        Finding at(int r) {
            return rows.get(r);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return cols.length;
        }

        @Override
        public String getColumnName(int c) {
            return cols[c];
        }

        @Override
        public Object getValueAt(int r, int c) {
            Finding f = rows.get(r);
            switch (c) {
                case 0: return f.level.label;
                case 1: return f.target;
                case 2: return f.block;
                case 3: return f.recType;
                case 4: return f.oldNo == null ? "" : f.oldNo;
                case 5: return f.newNo == null ? "" : f.newNo;
                case 6: return f.field;
                case 7: return f.field.isEmpty() ? "" : "[" + f.oldValue + "]";
                case 8: return f.field.isEmpty() ? "" : "[" + f.newValue + "]";
                default: return f.fullMessage();
            }
        }
    }

    private final class FindingRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        private final Font mono = new Font(Font.MONOSPACED, Font.PLAIN, 12);

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r,
                int c) {
            Component comp = super.getTableCellRendererComponent(t, v, sel, focus, r, c);
            Log.Level lv = findingModel.at(r).level;
            if (!sel) {
                comp.setBackground(lv == Log.Level.ERROR ? NG_BG : lv == Log.Level.WARN ? WARN_BG : Color.WHITE);
                comp.setForeground(Color.BLACK);
            }
            comp.setFont(c == 7 || c == 8 ? mono : t.getFont());
            setToolTipText(v == null ? null : v.toString());
            return comp;
        }
    }
}
