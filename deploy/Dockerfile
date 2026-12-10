FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY catatlah/src ./catatlah/src
COPY catatlah/web ./catatlah/web
COPY catatlah/index.html ./catatlah/index.html
RUN mkdir -p /src/catatlah/out/classes && javac --release 17 -encoding UTF-8 -d /src/catatlah/out/classes /src/catatlah/src/catatlah/*.java && printf 'Main-Class: catatlah.Main\n' > /src/catatlah/out/manifest.txt && jar --create --file /src/catatlah/out/catatlah.jar --manifest /src/catatlah/out/manifest.txt -C /src/catatlah/out/classes .

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/catatlah/out/catatlah.jar /app/catatlah.jar
COPY --from=build /src/catatlah/web /app/web
COPY --from=build /src/catatlah/index.html /app/index.html
RUN mkdir -p /app/data
ENV HOST=0.0.0.0
ENV DATA_DIR=/app/data
ENV WEB_DIR=/app/web
ENV COOKIE_SECURE=true
EXPOSE 8080
CMD ["java", "-jar", "/app/catatlah.jar"]
