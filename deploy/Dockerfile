# Build and run CATATLAH in production (Railway / Docker).
# Secrets like AI_API_KEY must be set in Railway Variables (never baked into the image).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY catatlah/src ./catatlah/src
COPY catatlah/web ./catatlah/web
COPY catatlah/index.html ./catatlah/index.html
RUN mkdir -p /src/catatlah/out/classes && \
    javac --release 17 -Xlint:all -Werror -encoding UTF-8 -d /src/catatlah/out/classes $(find /src/catatlah/src -name '*.java') && \
    printf 'Main-Class: catatlah.Main\n' > /src/catatlah/out/manifest.txt && \
    jar --create --file /src/catatlah/out/catatlah.jar --manifest /src/catatlah/out/manifest.txt -C /src/catatlah/out/classes .

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/catatlah/out/catatlah.jar /app/catatlah.jar
COPY --from=build /src/catatlah/web /app/web
COPY --from=build /src/catatlah/index.html /app/index.html
RUN mkdir -p /app/data

# Non-secret production defaults (Railway overrides PORT automatically; set AI_API_KEY in Railway Variables)
ENV HOST=0.0.0.0 \
    PORT=8080 \
    DATA_DIR=/app/data \
    WEB_DIR=/app/web \
    COOKIE_SECURE=true \
    AI_API_STYLE=anthropic \
    AI_API_URL=https://api.ilmu.ai/anthropic/v1/messages \
    AI_MODEL=ilmu-glm-5.3-flash \
    OCR_MODEL=ilmu-v3.1 \
    AI_TIMEOUT_SECONDS=20 \
    AI_MAX_TOKENS=800 \
    DEMO_USERNAME=test \
    DEMO_PASSWORD=12345678

EXPOSE 8080
VOLUME ["/app/data"]
CMD ["java", "-jar", "/app/catatlah.jar"]
