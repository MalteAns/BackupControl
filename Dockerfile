FROM eclipse-temurin:21-jdk-jammy

WORKDIR /app
COPY backupControl-server.jar /app/server.jar

CMD ["java", "-jar", "/app/server.jar"]