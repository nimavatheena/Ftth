package com.ftthplanner.survey.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ftthplanner.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhotoStorageTest {

    @TempDir
    Path dir;

    private FileSystemPhotoStorage storage() {
        return new FileSystemPhotoStorage(new AppProperties(
                new AppProperties.Cors(List.of("x")),
                new AppProperties.Jwt("x".repeat(32), Duration.ofMinutes(1), Duration.ofDays(1), Duration.ofDays(2)),
                new AppProperties.Auth(5, Duration.ofMinutes(15)),
                new AppProperties.Storage(dir.toString())));
    }

    @Test
    void saveOpenDelete() throws Exception {
        var s = storage();
        s.save("survey-1/a.jpg", "hello".getBytes(StandardCharsets.UTF_8));
        try (var in = s.open("survey-1/a.jpg")) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        }
        s.save("survey-1/b.jpg", new byte[] {1});
        s.delete("survey-1/a.jpg");
        assertThat(dir.resolve("survey-1/a.jpg")).doesNotExist();
        s.deleteAll("survey-1");
        assertThat(dir.resolve("survey-1")).doesNotExist();
        s.deleteAll("survey-1"); // idempotent
    }

    @Test
    void keysCannotEscapeTheRoot() {
        var s = storage();
        assertThatThrownBy(() -> s.save("../outside.jpg", new byte[] {1})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.resolve("a/../../x")).isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(dir.getParent().resolve("outside.jpg"))).isFalse();
    }

    @Test
    void detectsImageTypesFromBytesNotNames() {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0};
        byte[] webp = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII);
        byte[] heic = "\0\0\0\u0018ftypheic\0\0\0\0".getBytes(StandardCharsets.US_ASCII);
        byte[] html = "<html><script>".getBytes(StandardCharsets.US_ASCII);
        assertThat(ImageType.detect(jpeg)).contains(ImageType.JPEG);
        assertThat(ImageType.detect(png)).contains(ImageType.PNG);
        assertThat(ImageType.detect(webp)).contains(ImageType.WEBP);
        assertThat(ImageType.detect(heic)).contains(ImageType.HEIC);
        assertThat(ImageType.detect(html)).isEmpty();
        assertThat(ImageType.detect(new byte[0])).isEmpty();
    }
}
