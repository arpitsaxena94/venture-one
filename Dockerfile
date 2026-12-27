FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
COPY settings.xml .
RUN for attempt in 1 2 3 4 5; do \
      mvn -s settings.xml -B -DskipTests dependency:go-offline && exit 0; \
      result=$?; \
      if [ "$attempt" -eq 5 ]; then exit "$result"; fi; \
      sleep $((attempt * 10)); \
    done
COPY src ./src
RUN for attempt in 1 2 3 4 5; do \
      mvn -s settings.xml -B -DskipTests package && exit 0; \
      result=$?; \
      if [ "$attempt" -eq 5 ]; then exit "$result"; fi; \
      sleep $((attempt * 10)); \
    done

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/target/venture-one-1.0.0.jar app.jar
EXPOSE 8090
ENTRYPOINT ["sh","-c","java -Dserver.port=${PORT:-8090} -jar /app/app.jar"]
