# Backend G7 (TEC-INFRA-T005). Imagen sin secretos: la clave de firma, la CA de la base,
# la lista de contraseñas comunes y las credenciales llegan en el despliegue como
# variables o archivos secretos (docs/despliegue/DESPLIEGUE-T005.md).

# --- Build: el jar se construye dentro de la imagen; las pruebas corren en el CI. ---
FROM eclipse-temurin:21-jdk AS build
WORKDIR /fuente
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && \
    for attempt in 1 2 3; do \
      if ./gradlew --no-daemon dependencies > /dev/null; then exit 0; fi; \
      if [ "$attempt" -eq 3 ]; then break; fi; \
      delay=$((attempt * 20)); \
      echo "Gradle dependency download failed; retry $((attempt + 1))/3 in ${delay}s." >&2; \
      sleep "$delay"; \
    done; \
    echo "Gradle dependency download failed after 3 attempts." >&2; \
    exit 1
COPY src src
RUN for attempt in 1 2 3; do \
      if ./gradlew --no-daemon bootJar -x test; then \
        cp build/libs/auth-service-*-SNAPSHOT.jar /fuente/app.jar; \
        exit 0; \
      fi; \
      if [ "$attempt" -eq 3 ]; then break; fi; \
      delay=$((attempt * 20)); \
      echo "Gradle bootJar failed; retry $((attempt + 1))/3 in ${delay}s." >&2; \
      sleep "$delay"; \
    done; \
    echo "Gradle bootJar failed after 3 attempts." >&2; \
    exit 1

# --- Runtime: solo JRE, usuario sin privilegios. ---
FROM eclipse-temurin:21-jre-resolute@sha256:894c3a4a5504a844f6b51d2c6c4b15cff27b5a87641cb8d2d89c810a82782be2
# Actualizar glibc hasta que la base Temurin incorpore la revisión 2.43-2ubuntu2.8.
RUN apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install -y --only-upgrade --no-install-recommends \
        libc-bin libc-gconv-modules-extra libc6 locales \
    && rm -rf /var/lib/apt/lists/*
RUN groupadd --system g7 && useradd --system --gid g7 --home-dir /app --shell /usr/sbin/nologin g7 \
    && mkdir -p /app /run/config/g7 && chown -R g7:g7 /app
WORKDIR /app
COPY --from=build --chown=g7:g7 /fuente/app.jar app.jar
USER g7

ENV PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/urandom"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
