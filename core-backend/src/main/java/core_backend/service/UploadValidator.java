package core_backend.service;

import core_backend.exception.InvalidUploadException;
import core_backend.exception.UnsupportedFileTypeException;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Checks an upload by its content. The client's filename and Content-Type are ignored.
 * The size limit is enforced earlier, by the multipart configuration.
 */
@Component
public class UploadValidator {

    /** Guards the worker against small files that decode to huge images. */
    static final long MAX_PIXELS = 50_000_000;

    public ImageType validate(byte[] content) {
        if (content.length == 0) {
            throw new InvalidUploadException("File is empty");
        }
        ImageType type = ImageType.detect(content).orElseThrow(UnsupportedFileTypeException::new);
        if (readPixelCount(content, type) > MAX_PIXELS) {
            throw new InvalidUploadException("Image dimensions are too large");
        }
        return type;
    }

    /** Reads only the image header, so the pixels are never decoded here. */
    private long readPixelCount(byte[] content, ImageType type) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(type.name());
        ImageReader reader = readers.next();
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            reader.setInput(input);
            return (long) reader.getWidth(0) * reader.getHeight(0);
        } catch (IOException | RuntimeException e) {
            // The signature matched, but the rest is not a readable image.
            throw new UnsupportedFileTypeException();
        } finally {
            reader.dispose();
        }
    }
}
