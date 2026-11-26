# ==============================================================================
# SmartHire AI - Candidate Service Production Multi-stage Dockerfile
# ==============================================================================
FROM eclipse-temurin:17-jre-jammy AS runtime

RUN apt-get update && \
    apt-get install -y --no-install-recommends curl && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd -r -g 10001 smarthire && \
    useradd -r -u 10001 -g smarthire -m -d /app smarthire && \
    mkdir -p /var/smarthire/uploads && \
    chown -R smarthire:smarthire /var/smarthire

WORKDIR /app

ARG JAR_FILE=target/*.jar
COPY --chown=smarthire:smarthire ${JAR_FILE} app.jar

ENV JAVA_OPTS="-XX:+UseG1GC -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENV SPRING_PROFILES_ACTIVE=prod

USER smarthire

EXPOSE 8083

HEALTHCHECK --interval=20s --timeout=5s --start-period=30s --retries=3 \
  CMD curl -sf http://localhost:8083/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
