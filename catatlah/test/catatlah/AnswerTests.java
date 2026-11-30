package catatlah;

import java.nio.file.Path;

/** The Ask page answers the three suggested questions from the book itself, without the model. */
final class AnswerTests {

    private AnswerTests() {
    }

    static String doneLine(String body) {
        for (String line : body.split("\n")) {
            if (line.contains("\"type\":\"done\"")) {
                return line;
            }
        }
        return "";
    }

    static void run() throws Exception {
        Path root = TestRunner.tempDir("answers");
        WebServer server = HardeningTests.start(root);
        try {
            WebTests.Browser aina = new WebTests.Browser(server.getPort());
            TestRunner.eq(200, aina.post("/api/register",
                    "{\"username\":\"aina\",\"password\":\"password123\"}").status, "register");
            TestRunner.eq(200, aina.post("/api/entries", "{\"type\":\"expense\",\"amount\":\"12.50\","
                    + "\"description\":\"Nasi lemak\",\"category\":\"Food\"}").status, "one food entry");

            TestRunner.suite("Answers: the three questions on the Ask page");
            TestRunner.test("food this month is added up", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"Food this month\"}");
                TestRunner.eq(200, r.status, r.body);
                String done = doneLine(r.body);
                TestRunner.contains(done, "\"source\":\"LEDGER\"", "answered from the ledger");
                TestRunner.contains(done, "\"text\":\"RM 12.50 spent on food\"", "the sum");
                TestRunner.contains(done.replace("\\\"", "\""), "\"action\":\"entries\"", "links to the entries");
            });
            TestRunner.test("budget left this month is the budget minus spending", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"Budget left this month\"}");
                TestRunner.eq(200, r.status, r.body);
                String done = doneLine(r.body);
                TestRunner.contains(done, "\"source\":\"LEDGER\"", "answered from the ledger");
                TestRunner.check(done.contains("left in your budget") || done.contains("over your budget"),
                        "says what is left: " + done);
            });
            TestRunner.test("due before payday is the unpaid instalments", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"Due before payday\"}");
                TestRunner.eq(200, r.status, r.body);
                String done = doneLine(r.body);
                TestRunner.contains(done, "\"source\":\"LEDGER\"", "answered from the ledger");
                TestRunner.contains(done, "due by payday", "the sum");
            });
            TestRunner.test("the question can be asked the way people type it", () -> {
                for (String question : new String[]{"how much did i spend on food this month",
                        "How much have I spent on Food this month?", "food spending this month"}) {
                    WebTests.Resp r = aina.post("/api/companion/stream",
                            "{\"message\":\"" + question + "\"}");
                    TestRunner.eq(200, r.status, r.body);
                    String done = doneLine(r.body).replace("\\\"", "\"");
                    TestRunner.contains(done, "\"text\":\"RM 12.50 spent on food\"", question);
                    TestRunner.contains(done, "\"category\":\"Food\"", "the category keeps its name");
                }
            });
            TestRunner.test("spending this month adds every category", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"how much did i spend this month\"}");
                TestRunner.eq(200, r.status, r.body);
                String done = doneLine(r.body).replace("\\\"", "\"");
                TestRunner.contains(done, "\"source\":\"LEDGER\"", "answered from the ledger");
                TestRunner.contains(done, "\"text\":\"RM 12.50 spent this month\"", "the sum");
            });
            TestRunner.test("a word that is not a category points at the suggestions", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"groceries this month\"}");
                TestRunner.eq(200, r.status, r.body);
                TestRunner.contains(doneLine(r.body), "\"note\":\"ASK_GUIDE\"", "not answered from the ledger");
            });
            TestRunner.test("a question outside the three points at the suggestions", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"food this week\"}");
                TestRunner.eq(200, r.status, r.body);
                String done = doneLine(r.body);
                TestRunner.check(!done.contains("\"source\":\"LEDGER\""), "not answered from the ledger");
                TestRunner.contains(done, "\"note\":\"ASK_GUIDE\"", "points at the suggested questions");
            });
            TestRunner.test("a memo is saved and acknowledged", () -> {
                WebTests.Resp r = aina.post("/api/companion/stream", "{\"message\":\"remember: lunch is RM8\"}");
                TestRunner.eq(200, r.status, r.body);
                TestRunner.contains(doneLine(r.body), "Note saved. You can find it in History.", "acknowledged");
            });
        } finally {
            server.stop();
        }
    }
}
