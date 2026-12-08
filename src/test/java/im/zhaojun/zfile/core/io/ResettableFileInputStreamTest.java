package im.zhaojun.zfile.core.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ResettableFileInputStreamTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("超过 readlimit 后仍可多次回到非零标记位置，复制从当前位置开始")
    void reset_afterReadingBeyondLimit_replaysFromMarkedPosition() throws Exception {
        byte[] content = new byte[256 * 1024];
        new Random(862).nextBytes(content);
        Path source = Files.write(tempDir.resolve("source.bin"), content);
        Path target = tempDir.resolve("target.bin");
        try (ResettableFileInputStream input = new ResettableFileInputStream(source)) {
            input.skipNBytes(13);
            input.mark(1);
            assertEquals(content.length - 13L, input.transferTo(OutputStream.nullOutputStream()));
            input.reset();
            assertArrayEquals(Arrays.copyOfRange(content, 13, content.length), input.readAllBytes());
            input.reset();
            try (OutputStream output = Files.newOutputStream(target)) {
                assertEquals(content.length - 13L, input.transferTo(output));
            }
        }
        assertArrayEquals(Arrays.copyOfRange(content, 13, content.length), Files.readAllBytes(target));
    }

    @Test
    @DisplayName("未标记时拒绝回读，避免隐式改变读取位置")
    void reset_withoutMark_throwsIOException() throws Exception {
        Path source = Files.writeString(tempDir.resolve("source.txt"), "abc");
        try (ResettableFileInputStream input = new ResettableFileInputStream(source)) {
            assertThrows(IOException.class, input::reset);
        }
    }

}