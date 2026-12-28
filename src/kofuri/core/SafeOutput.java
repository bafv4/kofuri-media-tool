package kofuri.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** 検証済みのファイルだけを新しい名前で公開する。既存の媒体・ログは上書きしない。 */
public final class SafeOutput {
    private SafeOutput() { }

    public static void save(Path target, byte[] data) throws IOException {
        Path dest = target.toAbsolutePath();
        Path temp = Files.createTempFile(dest.getParent(), ".kofuri-", ".tmp");
        try {
            try (FileChannel file = FileChannel.open(temp, StandardOpenOption.WRITE, StandardOpenOption.READ)) {
                ByteBuffer source = ByteBuffer.wrap(data);
                while (source.hasRemaining()) file.write(source);
                file.force(true);
                file.position(0);
                ByteBuffer buffer = ByteBuffer.allocate(8192);
                int pos = 0;
                while (file.read(buffer) != -1) {
                    buffer.flip();
                    while (buffer.hasRemaining()) {
                        if (pos >= data.length || buffer.get() != data[pos++]) {
                            throw new IOException("保存内容が一致しません。");
                        }
                    }
                    buffer.clear();
                }
                if (pos != data.length) throw new IOException("保存サイズが一致しません。");
            }
            // ATOMIC_MOVE は既存ファイルを置換し得るため、新規作成のみの移動を使用。
            Files.move(temp, dest);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
