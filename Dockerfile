FROM node:22-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace
COPY pom.xml ./
COPY src/ src/
COPY deployment/ deployment/
RUN mvn -B -DskipTests package
COPY --from=frontend /app/frontend/dist/ /tmp/evalia-ui/
RUN mkdir -p /tmp/evalia-ui/WEB-INF/classes \
    && cp deployment/WEB-INF/web.xml deployment/WEB-INF/jboss-web.xml /tmp/evalia-ui/WEB-INF/ \
    && javac --release 21 -encoding UTF-8 \
       -cp /root/.m2/repository/jakarta/platform/jakarta.jakartaee-api/10.0.0/jakarta.jakartaee-api-10.0.0.jar \
       -d /tmp/evalia-ui/WEB-INF/classes deployment/Entry.java \
    && jar --create --file target/ROOT.war -C /tmp/evalia-ui .

FROM quay.io/wildfly/wildfly:41.0.1.Final-jdk21
COPY --from=builder /workspace/target/evalia.war /opt/jboss/wildfly/standalone/deployments/evalia.war
COPY --from=builder /workspace/target/ROOT.war /opt/jboss/wildfly/standalone/deployments/ROOT.war
EXPOSE 10000
CMD ["/bin/sh", "-c", "exec /opt/jboss/wildfly/bin/standalone.sh -b 0.0.0.0 -Djboss.http.port=${PORT:-10000}"]
