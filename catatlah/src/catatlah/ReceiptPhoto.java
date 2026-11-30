package catatlah;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Checks the receipt photo the browser sends before it is stored with an entry.
 * The page already shrinks the image, so this only turns away what would not fit
 * the .txt line: more than 224 KB of base64, anything that is not a readable
 * JPEG, and anything larger than 1600 px on a side.
 */
final class ReceiptPhoto {

    static final int MAX_ENCODED_LENGTH = 224_000;
    static final int MAX_SIDE = 1600;

    private ReceiptPhoto() {
    }

    /** Returns the encoded photo unchanged, or "" when there is none. */
    static String checked(String encoded) throws ApiException {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        if (encoded.length() > MAX_ENCODED_LENGTH) {
            throw new ApiException(413, "The receipt photo is too large. Choose a smaller image.");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Could not read the receipt photo. Choose the image again.");
        }
        try {
            checkJpeg(bytes);
        } catch (IOException e) {
            throw new ApiException(400, "Could not read the receipt photo. Choose the image again.");
        }
        return encoded;
    }

    private static void checkJpeg(byte[] bytes) throws IOException {
        if (bytes.length < 4 || (bytes[bytes.length - 2] & 0xFF) != 0xFF
                || (bytes[bytes.length - 1] & 0xFF) != 0xD9) {
            throw new IOException("Missing JPEG end marker");
        }
        ImageReader reader = null;
        try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IOException("Unknown image format");
            }
            reader = readers.next();
            reader.setInput(in, true, true);
            if (!"JPEG".equalsIgnoreCase(reader.getFormatName())) {
                throw new IOException("Unsupported receipt image");
            }
            if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) {
                throw new IOException("Unsupported receipt image");
            }
            BufferedImage image = reader.read(0);
            if (image == null) {
                throw new IOException("Unsupported receipt image");
            }
        } finally {
            if (reader != null) {
                reader.dispose();
            }
        }
    }
}
