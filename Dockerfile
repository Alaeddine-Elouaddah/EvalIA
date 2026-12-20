# --- Frontend (Vite/React) ---
FROM node:22-alpine AS frontend
WORKDIR /f
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# --- Backend (Jakarta EE WAR) ---
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /b
COPY pom.xml ./
RUN mvn -q -B dependency:go-offline -DskipTests || true
COPY src ./src
RUN mvn -q -B package -DskipTests

# --- Frontend packaged as ROOT.war (SPA fallback on 404) ---
FROM eclipse-temurin:21-jdk AS rootwar
COPY --from=frontend /f/dist /root-war
RUN mkdir -p /root-war/WEB-INF && printf '%s\n' \
  '<?xml version="1.0" encoding="UTF-8"?>' \
  '<web-app xmlns="https://jakarta.ee/xml/ns/jakartaee" version="6.0">' \
  '  <error-page><error-code>404</error-code><location>/index.html</location></error-page>' \
  '</web-app>' > /root-war/WEB-INF/web.xml \
 && cd /root-war && jar cf /ROOT.war .

# --- Runtime: WildFly ---
FROM quay.io/wildfly/wildfly:34.0.0.Final-jdk21
# Libère "/" pour ROOT.war (retire la page d'accueil WildFly)
RUN sed -i '/<location name="\/" handler="welcome-content"\/>/d' /opt/jboss/wildfly/standalone/configuration/standalone.xml
COPY --from=backend /b/target/evalia.war /opt/jboss/wildfly/standalone/deployments/evalia.war
COPY --from=rootwar /ROOT.war /opt/jboss/wildfly/standalone/deployments/ROOT.war
CMD ["sh", "-c", "exec /opt/jboss/wildfly/bin/standalone.sh -b 0.0.0.0 -Djboss.http.port=${PORT:-8080}"]
