package core_backend.service;

import core_backend.exception.InvalidUploadException;
import core_backend.exception.UnsupportedFileTypeException;
import core_backend.support.TestImages;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadValidatorTest {

    private final UploadValidator validator = new UploadValidator();

    @Test
    void detectsTypeFromContent() {
        assertThat(validator.validate(TestImages.image("png", 10, 10))).isEqualTo(ImageType.PNG);
        assertThat(validator.validate(TestImages.image("jpg", 10, 10))).isEqualTo(ImageType.JPEG);
    }

    @Test
    void rejectsEmptyFile() {
        assertThatThrownBy(() -> validator.validate(new byte[0])).isInstanceOf(InvalidUploadException.class);
    }

    @Test
    void rejectsOtherContent() {
        byte[] pdf = "%PDF-1.7 not an image".getBytes(StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> validator.validate(pdf)).isInstanceOf(UnsupportedFileTypeException.class);
    }

    @Test
    void rejectsSignatureWithoutImage() {
        byte[] signatureOnly = Arrays.copyOf(TestImages.png(), 8);
        assertThatThrownBy(() -> validator.validate(signatureOnly)).isInstanceOf(UnsupportedFileTypeException.class);
    }

    @Test
    void rejectsHugeDimensionsWithoutDecoding() {
        byte[] png = TestImages.png();
        // Patch width and height in the IHDR chunk, then fix the chunk checksum.
        ByteBuffer buffer = ByteBuffer.wrap(png).putInt(16, 50_000).putInt(20, 50_000);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 17);
        buffer.putInt(29, (int) crc.getValue());

        assertThatThrownBy(() -> validator.validate(png)).isInstanceOf(InvalidUploadException.class);
    }
}
