# Build and run CATATLAH. Usage (from the project root):
#   docker build -f deploy/Dockerfile -t catatlah .
#   docker run -p 8080:8080 -v catatlah-data:/app/data -e CATATLAH_SHARE_SIGNING_KEY=... catatlah
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY server ./server
COPY web ./web
COPY build.sh ./
RUN JAVA_HOME=/opt/java/openjdk ./build.sh

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 catatlah
WORKDIR /app
COPY --from=build /src/out/catatlah.jar /app/catatlah.jar
COPY --from=build /src/web /app/web
RUN mkdir -p /app/data && chown catatlah /app/data
USER catatlah
ENV PORT=8080 CATATLAH_DATA_DIR=/app/data CATATLAH_WEB_DIR=/app/web CATATLAH_SECURE_COOKIE=1
EXPOSE 8080
VOLUME ["/app/data"]
CMD ["java", "-jar", "/app/catatlah.jar"]
