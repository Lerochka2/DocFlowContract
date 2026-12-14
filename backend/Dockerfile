FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
ARG DOCFLOW_BUILD_PROXY_HOST
ARG DOCFLOW_BUILD_PROXY_PORT
COPY pom.xml ./
COPY src ./src
RUN if [ -n "$DOCFLOW_BUILD_PROXY_HOST" ]; then \
      printf '<settings><proxies><proxy><id>docflow-build</id><active>true</active><protocol>http</protocol><host>%s</host><port>%s</port></proxy></proxies></settings>' "$DOCFLOW_BUILD_PROXY_HOST" "$DOCFLOW_BUILD_PROXY_PORT" > /tmp/maven-settings.xml; \
      mvn -B -s /tmp/maven-settings.xml -DskipTests package; \
    else \
      mvn -B -DskipTests package; \
    fi

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --from=build /build/target/docflow-backend-*.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
