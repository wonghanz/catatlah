package catatlah;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import javax.imageio.ImageIO;

/** Receipt photos: checked before storing, saved in entries.txt, and read back by their owner only. */
final class PhotoTests {

    private PhotoTests() {
    }

    /** A real JPEG of the given size, as the page would send it. */
    static String jpeg(int side) throws Exception {
        BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    static String idOf(String body) {
        int at = body.indexOf("\"id\":\"");
        int start = at + 6;
        return body.substring(start, body.indexOf('"', start));
    }

    static void run() throws Exception {
        Path root = TestRunner.tempDir("photos");
        WebServer server = HardeningTests.start(root);
        try {
            WebTests.Browser aina = new WebTests.Browser(server.getPort());
            TestRunner.eq(200, aina.post("/api/register",
                    "{\"username\":\"aina\",\"password\":\"password123\"}").status, "register");

            TestRunner.suite("Photos: a receipt keeps its picture");
            String photo = jpeg(120);
            WebTests.Resp saved = aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"12.00\","
                    + "\"description\":\"Lunch receipt\",\"category\":\"Food\",\"source\":\"receipt\",\"photo\":\""
                    + photo + "\"}");
            String id = idOf(saved.body);
            TestRunner.test("the entry is marked and the picture comes back", () -> {
                TestRunner.eq(200, saved.status, saved.body);
                TestRunner.contains(saved.body, "\"hasPhoto\":true", "marked as having a photo");
                WebTests.Resp read = aina.get("/api/entries/photo?id=" + id);
                TestRunner.eq(200, read.status, read.body);
                TestRunner.contains(read.body, photo, "the same picture");
            });
            TestRunner.test("the picture is written to entries.txt", () -> {
                String[] lines = Files.readString(root.resolve("data").resolve("entries.txt"),
                        StandardCharsets.UTF_8).split("\n");
                String line = "";
                for (String row : lines) {
                    if (row.contains(id)) {
                        line = row;
                    }
                }
                LedgerRecord back = LedgerRecord.fromFields(TxtCodec.split(line));
                TestRunner.eq(photo, back.getReceiptPhoto(), "photo on disk");
            });
            TestRunner.test("an edit keeps the picture", () -> {
                TestRunner.eq(200, aina.post("/api/entries/update", "{\"id\":\"" + id
                        + "\",\"amount\":\"13.00\",\"description\":\"Lunch receipt edited\"}").status, "edit");
                WebTests.Resp read = aina.get("/api/entries/photo?id=" + id);
                TestRunner.eq(200, read.status, "still there");
                TestRunner.contains(read.body, photo, "same picture after the edit");
            });

            TestRunner.suite("Photos: refused at the door");
            TestRunner.test("an entry with no picture says so", () -> {
                WebTests.Resp plain = aina.post("/api/entries",
                        "{\"type\":\"expense\",\"amount\":\"3.00\",\"description\":\"Teh tarik\"}");
                TestRunner.eq(200, plain.status, plain.body);
                WebTests.Resp read = aina.get("/api/entries/photo?id=" + idOf(plain.body));
                TestRunner.eq(404, read.status, "no picture");
                TestRunner.contains(read.body, "This entry has no receipt photo.", "explained");
                TestRunner.eq(404, aina.get("/api/entries/photo?id=E99999").status, "unknown entry");
            });
            TestRunner.test("only a receipt expense may carry one", () -> {
                WebTests.Resp r = aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"4.00\","
                        + "\"description\":\"Typed by hand\",\"category\":\"Food\",\"photo\":\"" + photo + "\"}");
                TestRunner.eq(400, r.status, r.body);
                TestRunner.contains(r.body, "Photos can be attached to receipt expenses.", "explained");
            });
            TestRunner.test("a broken picture is refused", () -> {
                WebTests.Resp bad = aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"5.00\","
                        + "\"description\":\"Bad photo\",\"source\":\"receipt\",\"photo\":\"not a picture\"}");
                TestRunner.eq(400, bad.status, bad.body);
                TestRunner.contains(bad.body, "Could not read the receipt photo.", "explained");
                String png = Base64.getEncoder().encodeToString(
                        new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0, 1, 2, 3, 4});
                TestRunner.eq(400, aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"5.01\","
                        + "\"description\":\"Png photo\",\"source\":\"receipt\",\"photo\":\"" + png + "\"}").status,
                        "PNG bytes");
            });
            TestRunner.test("a picture over the limits is refused", () -> {
                String huge = "A".repeat(ReceiptPhoto.MAX_ENCODED_LENGTH + 1);
                WebTests.Resp r = aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"6.00\","
                        + "\"description\":\"Huge photo\",\"source\":\"receipt\",\"photo\":\"" + huge + "\"}");
                TestRunner.eq(413, r.status, r.body);
                TestRunner.contains(r.body, "The receipt photo is too large.", "explained");
            });
        } finally {
            server.stop();
        }

        TestRunner.test("the limits are what the page promises", () -> {
            TestRunner.check(!ReceiptPhoto.checked(jpeg(800)).isEmpty(), "a normal picture passes");
            try {
                ReceiptPhoto.checked(jpeg(ReceiptPhoto.MAX_SIDE + 1));
                TestRunner.check(false, "a picture over " + ReceiptPhoto.MAX_SIDE + " px should be refused");
            } catch (ApiException e) {
                TestRunner.eq(400, e.getStatus(), "status");
            }
            TestRunner.eq("", ReceiptPhoto.checked(""), "no picture is not an error");
        });
    }
}
