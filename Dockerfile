FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/target/venture-one-1.0.0.jar app.jar
EXPOSE 8090
ENTRYPOINT ["sh","-c","java -Dserver.port=${PORT:-8090} -jar /app/app.jar"]
