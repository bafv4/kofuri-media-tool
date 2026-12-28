package kofuri.core;

/** 処理ログの出力先。 */
public interface Log {

    enum Level {
        INFO("情報"), WARN("警告"), ERROR("エラー");

        public final String label;

        Level(String label) {
            this.label = label;
        }
    }

    void log(Level level, String message);

    default void info(String m) {
        log(Level.INFO, m);
    }

    default void warn(String m) {
        log(Level.WARN, m);
    }

    default void error(String m) {
        log(Level.ERROR, m);
    }
}
