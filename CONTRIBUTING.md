# Contributing to CATATLAH

Thank you for your interest in **CATATLAH**! Every contribution must preserve our pure-Java core constraints.

## Project Rules (Enforced by `RulesTests.java`)

1. **Zero external JARs:** Use only standard JDK 17+ APIs (`HttpURLConnection`, `HttpServer`, `Scanner`, etc.).
2. **Plain arrays only (`[]`):** Do not introduce `ArrayList`, `HashMap`, or other `java.util` collection classes in `catatlah/src/catatlah/`.
3. **No secrets in source:** Never commit `.env`, `config.txt`, or API keys. Use `catatlah/config.example.txt` as a template.
4. **Strict CSP frontend:** Never use `innerHTML`, `insertAdjacentHTML`, `eval()`, inline `<script>`, or inline `style=` in `catatlah/web/` or `index.html`.
5. **Deterministic money:** Keep all money arithmetic in integer `sen` (`long`), never `double` or `float`.

## Development Workflow

```sh
# Build, run all 227+ automated tests, and package catatlah.jar
sh build.sh

# Start web book (http://127.0.0.1:8080)
sh run.sh

# Start terminal console mode
java -jar out/catatlah.jar --console
```

Before opening a pull request, make sure `sh build.sh` passes with **0 failures**.
