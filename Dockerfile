FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY pom.xml mvnw ./
COPY .mvn .mvn
COPY bff/pom.xml bff/pom.xml
COPY usuarios-service/pom.xml usuarios-service/pom.xml
COPY pedidos-service/pom.xml pedidos-service/pom.xml
COPY envios-service/pom.xml envios-service/pom.xml
COPY notificaciones-service/pom.xml notificaciones-service/pom.xml
COPY rabbit-admin-service/pom.xml rabbit-admin-service/pom.xml
COPY kafka-admin-service/pom.xml kafka-admin-service/pom.xml
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY bff/src bff/src
COPY usuarios-service/src usuarios-service/src
COPY pedidos-service/src pedidos-service/src
COPY envios-service/src envios-service/src
COPY notificaciones-service/src notificaciones-service/src
COPY rabbit-admin-service/src rabbit-admin-service/src
COPY kafka-admin-service/src kafka-admin-service/src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -Dmaven.test.skip=true package \
    && mkdir /jars \
    && cp */target/*-1.0.0.jar /jars/

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS bff
COPY --from=build /jars/bff-1.0.0.jar app.jar
EXPOSE 8080

FROM runtime AS usuarios-service
COPY --from=build /jars/usuarios-service-1.0.0.jar app.jar
EXPOSE 8081

FROM runtime AS pedidos-service
COPY --from=build /jars/pedidos-service-1.0.0.jar app.jar
EXPOSE 8082

FROM runtime AS envios-service
COPY --from=build /jars/envios-service-1.0.0.jar app.jar
EXPOSE 8083

FROM runtime AS notificaciones-service
COPY --from=build /jars/notificaciones-service-1.0.0.jar app.jar
EXPOSE 8084

FROM runtime AS rabbit-admin-service
COPY --from=build /jars/rabbit-admin-service-1.0.0.jar app.jar
EXPOSE 8085

FROM runtime AS kafka-admin-service
COPY --from=build /jars/kafka-admin-service-1.0.0.jar app.jar
EXPOSE 8086
