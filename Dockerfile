FROM eclipse-temurin:17-jre-alpine
VOLUME /tmp
COPY target/*.jar app.jar
EXPOSE 8095
ENTRYPOINT ["java","-jar","/app.jar"]