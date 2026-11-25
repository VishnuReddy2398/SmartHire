# ==============================================================================
# SmartHire AI - API Gateway Production Multi-stage Dockerfile
# ==============================================================================
FROM eclipse-temurin:17-jre-jammy AS runtime

# Security hardening: Create unprivileged user/group
RUN groupadd -r -g 10001 smarthire && \
    useradd -r -u 10001 -g smarthire -m -d /app smarthire

WORKDIR /app

# Copy built artifact
ARG JAR_FILE=target/*.jar
COPY --chown=smarthire:smarthire ${JAR_FILE} app.jar

# JVM Performance Tuning & Container Ergonomics
ENV JAVA_OPTS="-XX:+UseG1GC -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENV SPRING_PROFILES_ACTIVE=prod

USER smarthire

EXPOSE 8080

HEALTHCHECK --interval=20s --timeout=5s --start-period=30s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
