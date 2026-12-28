package kofuri.core;

/** 媒体が全銀フォーマットとして読み取れない場合の例外。 */
public class MediaFormatException extends Exception {
    private static final long serialVersionUID = 1L;

    public MediaFormatException(String message) {
        super(message);
    }
}
